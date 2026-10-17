package com.youyu.framework.hotkey;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Expiry;
import com.github.benmanes.caffeine.cache.RemovalCause;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 热 key 探测器。
 * <p>
 * 统计各 key 在各自窗口内的访问次数，达到 {@link HotKeyRule#threshold()} 后判定为热 key，
 * 并通过 Micrometer 暴露发现事件与活跃数量指标。判定结果由调用方决定是否写入 JVM 本地缓存。
 */
public class HotKeyDetector {

	private static final Logger log = LoggerFactory.getLogger(HotKeyDetector.class);

	/** 长十六进制段（UUID / 哈希） */
	private static final Pattern HEX_HASH_PATTERN = Pattern.compile("[0-9a-fA-F]{8,}");
	/** 任意数字段 */
	private static final Pattern DIGIT_PATTERN = Pattern.compile("\\d+");

	private final Cache<String, FixedWindowCounter> counters;
	private final Set<String> activeHotKeys = ConcurrentHashMap.newKeySet();
	private final MeterRegistry meterRegistry;

	public HotKeyDetector(MeterRegistry meterRegistry, long maxTrackedKeys) {
		this.meterRegistry = meterRegistry;

		this.counters = Caffeine.newBuilder()
				.maximumSize(maxTrackedKeys)
				.expireAfter(new HotKeyExpiry())
				.removalListener((String key, FixedWindowCounter value, RemovalCause cause) -> {
					if (key != null) {
						activeHotKeys.remove(key);
					}
				})
				.build();

		Gauge.builder("hotkey.active.count", activeHotKeys, Set::size)
				.description("当前活跃热 key 数量")
				.register(meterRegistry);
	}

	/**
	 * 记录一次访问，返回该 key 当前是否已判定为热 key。
	 *
	 * @param key  业务缓存 key（如 {@code user:12345}）
	 * @param rule 判定规则
	 * @return 达到阈值返回 {@code true}，调用方据此决定是否写入本地缓存
	 */
	public boolean record(String key, HotKeyRule rule) {
		String compositeKey = key + "#" + rule.windowSeconds();
		FixedWindowCounter counter = counters.get(compositeKey,
				k -> new FixedWindowCounter(rule.windowSeconds()));
		long currentCount = counter.incrementAndSum();

		if (currentCount < rule.threshold()) {
			return false;
		}

		// 冷→热 转换：仅首次上报发现事件，避免持续热 key 每次命中都刷 Counter。
		// 计数器过期被回收后再次晋升热 key，会重新计为一次「发现」。
		if (activeHotKeys.add(compositeKey)) {
			String pattern = normalizeKey(key);
			meterRegistry.counter("hotkey.discovered.total",
					"key.pattern", pattern,
					"window.seconds", String.valueOf(rule.windowSeconds())
			).increment();
			if (log.isDebugEnabled()) {
				log.debug("Hot key discovered: pattern={}, window={}s, count={}, threshold={}",
						pattern, rule.windowSeconds(), currentCount, rule.threshold());
			}
		}
		return true;
	}

	/**
	 * 按策略执行「热 key 探测 + 缓存读取」的便捷模板，减少业务侧样板代码。
	 * <p>
	 * 三种策略的控制流：
	 * <ul>
	 *     <li>{@link HotKeyStrategy#HIT_SHORT_CIRCUIT}：先读缓存，命中直接返回；未命中回源，
	 *         值非空且达阈值时写缓存；</li>
	 *     <li>{@link HotKeyStrategy#RECORD_ALWAYS}：先计数，再读缓存，命中返回；未命中回源，
	 *         值非空且已判热时写缓存；</li>
	 *     <li>{@link HotKeyStrategy#SELECTIVE_CACHE}：先计数，热才读缓存，命中返回；热但未命中
	 *         则回源并写缓存；冷则直接回源、不写缓存。</li>
	 * </ul>
	 *
	 * @param key         业务缓存 key
	 * @param rule        判定规则
	 * @param strategy    使用策略
	 * @param cacheLoader 读缓存（本地 Caffeine 或 Redis 等）
	 * @param sourceLoader 回源（Redis 或 DB 等）
	 * @param cacheWriter 写缓存
	 * @return 读到的值，可能为 {@code null}
	 */
	public <T> T read(String key, HotKeyRule rule, HotKeyStrategy strategy,
			Supplier<T> cacheLoader, Supplier<T> sourceLoader, Consumer<T> cacheWriter) {
		return switch (strategy) {
			case HIT_SHORT_CIRCUIT -> {
				T cached = cacheLoader.get();
				if (cached != null) {
					yield cached;
				}
				T value = sourceLoader.get();
				if (value != null && record(key, rule)) {
					cacheWriter.accept(value);
				}
				yield value;
			}
			case RECORD_ALWAYS -> {
				boolean hot = record(key, rule);
				T cached = cacheLoader.get();
				if (cached != null) {
					yield cached;
				}
				T value = sourceLoader.get();
				if (value != null && hot) {
					cacheWriter.accept(value);
				}
				yield value;
			}
			case SELECTIVE_CACHE -> {
				if (record(key, rule)) {
					T cached = cacheLoader.get();
					if (cached != null) {
						yield cached;
					}
					T value = sourceLoader.get();
					if (value != null) {
						cacheWriter.accept(value);
					}
					yield value;
				}
				yield sourceLoader.get();
			}
		};
	}

	/**
	 * key 归一化：把可变的数字段 / 长哈希段替换为占位符，避免指标维度爆炸压垮 Prometheus。
	 * <pre>
	 * user:12345            → user:{id}
	 * order:20241016:888    → order:{id}:{id}
	 * session:a1b2c3d4e5f6  → session:{id}
	 * </pre>
	 */
	private String normalizeKey(String key) {
		if (key == null) {
			return "unknown";
		}
		// 正则预编译为常量，避免重复 Pattern.compile
		String normalized = HEX_HASH_PATTERN.matcher(key).replaceAll("{id}");
		return DIGIT_PATTERN.matcher(normalized).replaceAll("{id}");
	}

	/**
	 * 按窗口大小动态设置过期时间，保证上一个窗口计数（prevCount）活过一个完整窗口。
	 */
	private static final class HotKeyExpiry implements Expiry<String, FixedWindowCounter> {

		@Override
		public long expireAfterCreate(String key, FixedWindowCounter value, long currentTime) {
			return ttlNanos(value);
		}

		// record() 只用 get(key, mapping) 走「创建」路径，从不 put/replace 已有条目，
		// 因此 update 分支实际不会触发；这里是 Expiry 接口的抽象方法，必须实现，保留剩余 TTL 不变。
		@Override
		public long expireAfterUpdate(String key, FixedWindowCounter value,
				long currentTime, long currentDuration) {
			return currentDuration;
		}

		@Override
		public long expireAfterRead(String key, FixedWindowCounter value,
				long currentTime, long currentDuration) {
			return ttlNanos(value);
		}

		private long ttlNanos(FixedWindowCounter value) {
			// 2 倍窗口 + 5 秒缓冲
			return TimeUnit.SECONDS.toNanos(value.getWindowSeconds() * 2L + 5L);
		}
	}
}
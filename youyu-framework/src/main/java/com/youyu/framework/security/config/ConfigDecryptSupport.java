package com.youyu.framework.security.config;

import org.apache.commons.logging.LogFactory;
import org.springframework.boot.env.OriginTrackedMapPropertySource;
import org.springframework.boot.logging.DeferredLog;
import org.springframework.boot.origin.Origin;
import org.springframework.boot.origin.OriginTrackedValue;
import org.springframework.core.env.CompositePropertySource;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.PropertySource;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 配置解密通用逻辑
 * <p>
 * 遍历 environment 的所有 PropertySource（递归进入 {@link CompositePropertySource}，
 * 老式 bootstrap 上下文下 Nacos 配置整体包在名为 bootstrapProperties 的复合源里），
 * 把 {@value ConfigPropertyEncryptor#PREFIX} 开头的密文替换为明文。
 * <p>
 * 被 {@link ConfigDecryptEnvironmentPostProcessor}（启动期，一次覆盖全部已加载的源）与
 * {@link ConfigDecryptApplicationContextInitializer}（回放日志 + 兼容老式 bootstrap 上下文）复用。
 * 方法幂等，可重复调用。
 *
 * <h3>为什么不能只做「原地 put」</h3>
 * 经 Spring Boot 加载的 yml/properties（{@code YamlPropertySourceLoader} /
 * {@code PropertiesPropertySourceLoader}）一律用 {@code Collections.unmodifiableMap} 包装，
 * 并标记 {@code immutable=true}；jar 内 classpath 与外部 {@code file:} 一视同仁。
 * 对它 {@code put} 会抛 {@code UnsupportedOperationException} —— 早期实现 catch 之后只打一行
 * warn 就 return，结果是「日志说解密成功、实际值仍是密文」；而数据源是懒加载的，
 * 服务照样能启动，问题一路藏到第一次真正连库才炸。
 * <p>
 * 因此这里分两种情况，<b>两种都不改变源的个数、名字与优先级</b>：
 * <ol>
 *   <li>底层 Map 可变（典型是 Nacos 自己构造的 {@code NacosPropertySource}，内部是
 *       {@code LinkedHashMap}）：直接原地写入；</li>
 *   <li>底层 Map 不可变（Spring Boot 加载的<b>全部</b> yml/properties）：
 *       用一个<b>同内容、同名字</b>的可变副本替换它，{@code MutablePropertySources#replace}
 *       会保持它原来的位置 —— 命令行参数、环境变量等更高优先级的源不受影响，
 *       也不会多出一个 {@code xxx-decrypted} 源污染 {@code /actuator/env} 与 {@code --debug} 输出。</li>
 * </ol>
 */
public final class ConfigDecryptSupport {

	/**
	 * 启动早期日志用 {@link DeferredLog} 缓冲。
	 * <p>
	 * {@link ConfigDecryptEnvironmentPostProcessor} 运行在日志系统初始化<b>之前</b>，
	 * 直接打日志会被丢弃 —— 曾经因此出现「配置明明解密了、启动日志里却什么都没有」，
	 * 排查时极易误判成功能没生效。缓冲区在 {@link #replayLogs()} 时回放。
	 */
	private static final DeferredLog log = new DeferredLog();

	private ConfigDecryptSupport() {
	}

	/**
	 * 把启动早期缓冲的日志回放到真实 logger。
	 * <p>
	 * 由 {@link ConfigDecryptApplicationContextInitializer} 在 context 初始化阶段调用 ——
	 * 此时日志系统已就绪，回放后本次及后续的日志都能正常输出。
	 */
	public static void replayLogs() {
		log.switchTo(LogFactory.getLog(ConfigDecryptSupport.class));
	}

	/** 对 environment 中所有可枚举的配置源执行解密 */
	public static void decryptAll(ConfigurableEnvironment environment) {
		for (PropertySource<?> propertySource : environment.getPropertySources()) {
			decrypt(environment, propertySource);
		}
	}

	private static void decrypt(ConfigurableEnvironment environment, PropertySource<?> propertySource) {
		// 老式 bootstrap 上下文下 Nacos 配置包在 CompositePropertySource（bootstrapProperties）里；
		// 递归同时兼容任意复合源，零成本
		if (propertySource instanceof CompositePropertySource composite) {
			for (PropertySource<?> source : composite.getPropertySources()) {
				decrypt(environment, source);
			}
			return;
		}
		if (!(propertySource instanceof EnumerablePropertySource<?> ps)
				|| !(ps.getSource() instanceof Map)) {
			return;
		}

		// 先扫一遍：没有密文就完全不碰这个源（绝大多数源走的都是这条路，零额外开销）
		Map<String, String> plains = null;
		for (String name : ps.getPropertyNames()) {
			String text = asText(ps.getProperty(name));
			if (text != null && ConfigPropertyEncryptor.isEncrypted(text)) {
				if (plains == null) {
					plains = new LinkedHashMap<>();
				}
				plains.put(name, decrypt(name, text));
			}
		}
		if (plains == null) {
			return;
		}

		// 情况一：底层 Map 可变（如 Nacos 的 NacosPropertySource）—— 原地写入，源对象本身都不动
		@SuppressWarnings("unchecked")
		Map<String, Object> target = (Map<String, Object>) ps.getSource();
		try {
			target.putAll(plains);
			return;
		} catch (UnsupportedOperationException ignored) {
			// 情况二：不可变，走下面的副本替换
		}

		replaceWithMutableCopy(environment, ps, plains);
	}

	/**
	 * 把不可变源替换成同内容、同名字的可变副本。
	 * <p>
	 * 必须整份复制：{@code replace} 时如果漏掉某个键，该键就从这个源里消失了。
	 * 值统一包成 {@link OriginTrackedValue} —— 既保留 origin（{@code @ConfigurationProperties}
	 * 绑定失败时能定位到文件与行号），也保证 {@code OriginTrackedMapPropertySource#getProperty}
	 * 会正确解包成字符串。
	 */
	private static void replaceWithMutableCopy(ConfigurableEnvironment environment,
											   EnumerablePropertySource<?> ps,
											   Map<String, String> plains) {
		Map<?, ?> original = (Map<?, ?>) ps.getSource();

		Map<String, OriginTrackedValue> copy = new LinkedHashMap<>();
		for (String name : ps.getPropertyNames()) {
			Object value = original.get(name);
			copy.put(name, value instanceof OriginTrackedValue tracked
					? tracked
					: OriginTrackedValue.of(value, null));
		}
		plains.forEach((name, plain) -> {
			Object value = original.get(name);
			Origin origin = value instanceof OriginTrackedValue tracked ? tracked.getOrigin() : null;
			copy.put(name, OriginTrackedValue.of(plain, origin));
		});

		try {
			environment.getPropertySources()
					.replace(ps.getName(), new OriginTrackedMapPropertySource(ps.getName(), copy));
			// DeferredLog 是 commons-logging 的 Log，不支持 {} 占位符，只能拼接
			log.info("配置源[" + ps.getName() + "]底层不可变，已替换为同内容可变副本（解密 "
					+ plains.size() + " 项）");
		} catch (IllegalArgumentException e) {
			// 复合源内部的源不在顶层，replace 找不到锚点。此时必须明确报错，不能让密文静默流通
			log.error("无法替换配置源[" + ps.getName() + "]，以下配置项仍是密文: " + plains.keySet());
		}
	}

	/**
	 * 取出属性值的文本：兼容已解包的 String 与 {@link OriginTrackedValue} 包装两种情况。
	 * <p>
	 * {@code OriginTrackedMapPropertySource#getProperty} 会自动解包，普通
	 * {@code MapPropertySource} 不会，所以两种都要认。
	 */
	private static String asText(Object value) {
		if (value instanceof String text) {
			return text;
		}
		if (value instanceof OriginTrackedValue tracked && tracked.getValue() instanceof String text) {
			return text;
		}
		return null;
	}

	private static String decrypt(String name, String cipherText) {
		try {
			String plain = ConfigPropertyEncryptor.decrypt(cipherText.substring(ConfigPropertyEncryptor.PREFIX.length()));
			log.info("配置项[" + name + "]解密成功");
			return plain;
		} catch (RuntimeException e) {
			throw new IllegalStateException("配置项[" + name + "] 解密失败，请检查密文或密钥", e);
		}
	}
}

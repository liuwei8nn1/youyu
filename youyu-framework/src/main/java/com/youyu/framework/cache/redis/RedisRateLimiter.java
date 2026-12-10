package com.youyu.framework.cache.redis;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.exception.ErrorMessageException;
import com.youyu.common.model.Result;
import com.youyu.common.util.DateUtil;
import com.youyu.common.util.NumberUtil;
import com.youyu.common.i18n.I18N;
import lombok.Getter;
import org.jspecify.annotations.Nullable;
import org.springframework.data.redis.core.HashOperations;

/**
 * 频率限制工具类
 * <p>
 * 提供给业务方使用的频率限制基础能力，覆盖两类常见场景：
 * <ul>
 *     <li><b>请求间隔限流</b>：限制两次操作之间的最小时间间隔（防连点/防刷），见 {@link #assertFreqValid(String, long)}</li>
 *     <li><b>滑动窗口计数限流</b>：限制某段时间窗口内的请求次数，见 {@link #assertFreqValid(String, int, int, Predicate, Supplier)}</li>
 *     <li><b>按天限流</b>：限制某用户/某业务每天的最大请求次数，见 {@link DailyRateLimiter}</li>
 * </ul>
 * <p>
 * 底层基于 Redis，采用 {@link RedisUtil} 提供的原子操作，可跨实例生效。
 */
public class RedisRateLimiter {

	/**
	 * 断言请求频率正常，否则抛出异常
	 * <p>
	 * 采用「独占期」限流：在 {@code exclusivePeriodInMs} 毫秒内，同一 {@code redisKey} 只允许首次请求通过，
	 * 后续请求直接抛出频率过快异常。适用于防连点、防重复提交等场景。
	 *
	 * @param redisKey            用于标识被限制操作的 Redis key
	 * @param exclusivePeriodInMs 单次请求的独占时间（毫秒）
	 * @throws ErrorMessageException 当请求频率过快时抛出
	 */
	public static void assertFreqValid(String redisKey, long exclusivePeriodInMs) {
		if (!Boolean.TRUE.equals(RedisUtil.opsForValue().setIfAbsent(redisKey, "1", exclusivePeriodInMs, TimeUnit.MILLISECONDS))) {
			throw new ErrorMessageException(I18N.msg(BaseI18nKey.REQUEST_TOO_FAST), Result.TOO_MANY_REQUESTS, false).report();
		}
	}

	/**
	 * 断言请求频率正常（默认独占期 3s），否则抛出异常
	 *
	 * @param redisKey 用于标识被限制操作的 Redis key
	 * @throws ErrorMessageException 当请求频率过快时抛出
	 */
	public static void assertFreqValid(String redisKey) {
		assertFreqValid(redisKey, 3000);
	}

	/**
	 * 断言请求频率正常，超限时返回自定义文案 + 剩余等待秒数
	 * <p>
	 * 与 {@link #assertFreqValid(String, long)} 的区别只有两点，都是「冷却类」业务的刚需
	 * （如短信验证码「60 秒后再发」）：
	 * <ul>
	 *   <li>文案由调用方给（各业务提示不同），仍走 I18N，不写死；</li>
	 *   <li>把 key 的剩余 TTL 换算成秒数放进 {@code Result.ext.retryAfterSeconds}，
	 *       前端据此做倒计时，不必自己猜冷却时长。</li>
	 * </ul>
	 *
	 * @param redisKey            用于标识被限制操作的 Redis key
	 * @param exclusivePeriodInMs 独占期（毫秒）
	 * @param message             超限时返回给调用方的文案（调用方用 I18N 生成）
	 * @throws ErrorMessageException 当请求频率过快时抛出（code=429，HTTP 429）
	 */
	public static void assertFreqValid(String redisKey, long exclusivePeriodInMs, String message) {
		if (Boolean.TRUE.equals(RedisUtil.opsForValue().setIfAbsent(redisKey, "1", exclusivePeriodInMs, TimeUnit.MILLISECONDS))) {
			return;
		}
		// 拿不到 TTL（key 刚好过期 / 被删）时不给秒数，前端按默认节奏处理，不编一个假值
		final Long remainMs = RedisUtil.template().getExpire(redisKey, TimeUnit.MILLISECONDS);
		final Map<String, Object> ext = (remainMs != null && remainMs > 0)
				? Map.of("retryAfterSeconds", (remainMs + 999) / 1000)
				: Map.of();
		throw new ErrorMessageException(
				Result.error(Result.TOO_MANY_REQUESTS, message).setExt(ext), false).report();
	}

	/**
	 * 在「滑动窗口计数限流」保护下执行任务，超限时抛出异常或返回兜底值
	 * <p>
	 * 工作原理：
	 * <ol>
	 *     <li>对 {@code redisKey} 执行自增，首次自增时设置窗口过期时间 {@code perPeriodSecs}</li>
	 *     <li>自增值超过 {@code maxTimes} 时判定超限：有 {@code fallback} 则返回兜底值，否则抛出频率过快异常</li>
	 *     <li>任务执行失败（抛异常）或 {@code successTester} 判定失败时，对计数器回滚 -1</li>
	 * </ol>
	 *
	 * @param redisKey       用于标识被限制操作的 Redis key
	 * @param maxTimes       窗口内允许的最大请求次数
	 * @param perPeriodSecs  窗口时间长度（秒）
	 * @param successTester  成功判定器：任务返回后用于判断是否消费了一次额度（为 null 表示执行即视为成功，不回滚）
	 * @param task           要执行的业务任务
	 * @param fallback       超限时的兜底值提供者（为 null 时超限抛异常）
	 * @return 业务任务执行结果或兜底值
	 * @param <T> 返回值类型
	 * @throws ErrorMessageException 当请求频率过快且无兜底值时抛出
	 */
	public static <T> T assertFreqValid(final String redisKey, int maxTimes, int perPeriodSecs, @Nullable Predicate<? super T> successTester, Supplier<T> task, @Nullable Supplier<T> fallback) {
		final long increment = RedisUtil.opsForValue().increment(redisKey);
		if (increment == 1) {
			RedisUtil.template().expire(redisKey, perPeriodSecs, TimeUnit.SECONDS);
		} else {
			// 避免计数器长期存活导致 key 永不释放，偶尔刷新其过期时间
			if (increment % Math.max(maxTimes, 10) == 0) {
				RedisUtil.tryInitExpire(RedisUtil.template(), redisKey, perPeriodSecs, TimeUnit.SECONDS);
			}
			if (increment > maxTimes) {
				if (fallback == null) {
					throw new ErrorMessageException(I18N.msg(BaseI18nKey.REQUEST_TOO_FAST), Result.TOO_MANY_REQUESTS, false).report();
				}
				return fallback.get();
			}
		}
		boolean rollback = false;
		try {
			final T val = task.get();
			rollback = successTester != null && !successTester.test(val);
			return val;
		} catch (RuntimeException e) {
			rollback = true;
			throw e;
		} finally {
			if (rollback) {
				Long decrement = RedisUtil.opsForValue().decrement(redisKey);
				if (decrement < 0) {
					RedisUtil.template().delete(redisKey);
				}
			}
		}
	}

	/**
	 * 在「滑动窗口计数限流」保护下执行任务，超限时抛出异常（无法指定兜底值）
	 *
	 * @see #assertFreqValid(String, int, int, Predicate, Supplier, Supplier)
	 */
	public static <T> T assertFreqValid(final String redisKey, int maxTimes, int perPeriodSecs, @Nullable Predicate<? super T> successTester, Supplier<T> task) {
		return assertFreqValid(redisKey, maxTimes, perPeriodSecs, successTester, task, null);
	}

	/**
	 * 在「滑动窗口计数限流」保护下执行任务，执行即视为成功，超限时抛出异常
	 *
	 * @see #assertFreqValid(String, int, int, Predicate, Supplier, Supplier)
	 */
	public static <T> T assertFreqValid(final String redisKey, int maxTimes, int perPeriodSecs, Supplier<T> task) {
		return assertFreqValid(redisKey, maxTimes, perPeriodSecs, null, task, null);
	}

	/**
	 * 对指定业务操作按天进行限流的限流器
	 * <p>
	 * 一个 {@link DailyRateLimiter} 实例对应一类“按天限流”业务，通过 {@code redisKeyPrefix} 区分不同业务。
	 * 不限流维度（用户/IP 等）由调用方通过 {@code field}（一般是 业务前缀 + 用户ID ）传入。
	 * <p>
	 * key 形如：{@code $redisKeyPrefix$yyyyMMdd}（HASH 类型），field 为具体维度标识。
	 * 每天零点后 key 自然过期，实现“每天重置计数”。
	 */
	@Getter
	public static class DailyRateLimiter {

		/** 该限流业务对应的 Redis key 前缀 */
		final String redisKeyPrefix;

		public DailyRateLimiter(String redisKeyPrefix) {
			this.redisKeyPrefix = redisKeyPrefix;
		}

		/**
		 * 计算当前日期对应的 Redis key（每日一个 key，用于实现“按天重置”）
		 *
		 * @param now 当前时间
		 */
		private String dailyKey(LocalDateTime now) {
			return redisKeyPrefix + DateUtil.formatDate(now.toLocalDate(), DateUtil.PURE_DATE_FORMATTER);
		}

		/**
		 * 每次自增后确保 key 的过期时间已设置到当天结束，从而保证“每天零点自动重置计数”
		 *
		 * @param redisKey 当天的 Redis key
		 * @param now      当前时间
		 */
		private void keepAliveUntilEndOfDay(String redisKey, LocalDateTime now) {
			if (!RedisUtil.hasExpireTime(RedisUtil.template(), redisKey)) {
				RedisUtil.template().expire(redisKey, DateUtil.millisUntilEndOfDay(now), TimeUnit.MILLISECONDS);
			}
		}

		/**
		 * 返回当天当前指定 {@code field} 的请求次数，或对其自增 +1
		 *
		 * @param field        限制频率的具体标识（一般是 业务标识前缀 + 用户ID ）
		 * @param queryOrIncr  为 {@code true} 表示只查询当前次数；为 {@code false} 表示自增 +1 并返回自增后的次数
		 * @return 当前次数或自增后的次数
		 */
		public long times(String field, boolean queryOrIncr) {
			final LocalDateTime now = LocalDateTime.now();
			final String redisKey = dailyKey(now);
			final HashOperations<String, String, String> redisHash = RedisUtil.opsForHash();
			if (queryOrIncr) {
				final String val = redisHash.get(redisKey, field);
				return NumberUtil.getLong(val, 0);
			}
			final Long times = redisHash.increment(redisKey, field, 1L);
			keepAliveUntilEndOfDay(redisKey, now);
			return times;
		}

		/**
		 * 限制每日请求次数，并在保护下执行任务
		 * <p>
		 * 计数维度为 {@code field}，每天最多允许 {@code max} 次。超限时返回兜底值（若提供），否则抛出异常。
		 * 任务失败（抛异常）或 {@code successTester} 判定失败时，回滚本次计数 -1。
		 *
		 * @param field         限制频率的具体标识（一般是 业务标识前缀 + 用户ID ）
		 * @param max           每天允许的最大请求次数
		 * @param successTester 成功判定器（为 null 表示执行即视为成功，不回滚）
		 * @param task          要执行的业务任务
		 * @param fallback      超限时的兜底值提供者（为 null 时超限抛异常）
		 * @return 业务任务执行结果或兜底值
		 * @param <T> 返回值类型
		 * @throws ErrorMessageException 当当天请求次数超限且无兜底值时抛出
		 */
		public <T> T safeExec(String field, int max, @Nullable Predicate<? super T> successTester, Supplier<T> task, @Nullable Supplier<T> fallback) {
			final LocalDateTime now = LocalDateTime.now();
			final String redisKey = dailyKey(now);
			final HashOperations<String, String, String> redisHash = RedisUtil.opsForHash();
			long times = redisHash.increment(redisKey, field, 1L);
			keepAliveUntilEndOfDay(redisKey, now);
			if (times <= max) {
				boolean rollback = false;
				try {
					final T val = task.get();
					rollback = successTester != null && !successTester.test(val);
					return val;
				} catch (RuntimeException e) {
					rollback = true;
					throw e;
				} finally {
					if (rollback) {
						redisHash.increment(redisKey, field, -1L);
					}
				}
			} else {
				// 超限：这里不能 100% 保证回滚（并发下极端情况可能多回滚），但在业务中可以容忍
				redisHash.increment(redisKey, field, -1L);
				if (fallback == null) {
					throw new ErrorMessageException(I18N.msg(BaseI18nKey.DAILY_REQUEST_TOO_MANY), Result.TOO_MANY_REQUESTS, false).report();
				}
				return fallback.get();
			}
		}

		/**
		 * 限制每日请求次数，并在保护下执行任务（超限时抛异常，无法指定兜底值）
		 *
		 * @see #safeExec(String, int, Predicate, Supplier, Supplier)
		 */
		public <T> T safeExec(String field, int max, @Nullable Predicate<? super T> successTester, Supplier<T> task) {
			return safeExec(field, max, successTester, task, null);
		}

		/**
		 * 同时限制「请求频率（独占期 3s）」与「每日请求次数」，并在保护下执行任务
		 *
		 * @param field         限制频率的具体标识（一般是 业务标识前缀 + 用户ID ）
		 * @param max           每天允许的最大请求次数
		 * @param successTester 成功判定器（为 null 表示执行即视为成功，不回滚）
		 * @param task          要执行的业务任务
		 * @param fallback      超限时的兜底值提供者（为 null 时超限抛异常）
		 * @return 业务任务执行结果或兜底值
		 * @param <T> 返回值类型
		 */
		public <T> T fullSafeExec(String field, int max, @Nullable Predicate<? super T> successTester, Supplier<T> task, @Nullable Supplier<T> fallback) {
			assertFreqValid(RedisKeys.RATE_LIMIT_PREFIX + RedisKeys.SEPARATOR + "freq" + RedisKeys.SEPARATOR + field);
			return safeExec(field, max, successTester, task, fallback);
		}

		/**
		 * 同时限制「请求频率（独占期 3s）」与「每日请求次数」，并在保护下执行任务（超限时抛异常，无法指定兜底值）
		 *
		 * @see #fullSafeExec(String, int, Predicate, Supplier, Supplier)
		 */
		public <T> T fullSafeExec(String field, int max, @Nullable Predicate<? super T> successTester, Supplier<T> task) {
			return fullSafeExec(field, max, successTester, task, null);
		}

	}

}
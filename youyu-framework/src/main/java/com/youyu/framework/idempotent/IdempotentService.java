package com.youyu.framework.idempotent;

import com.youyu.common.exception.GenericErrorCode;

import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.i18n.AssertBusiness;
import com.youyu.common.model.Result;
import java.util.List;
import java.util.UUID;

import com.youyu.framework.cache.redis.RedisKeys;
import com.youyu.framework.cache.redis.RedisUtil;
import com.youyu.framework.context.Env;
import org.springframework.data.redis.core.script.DefaultRedisScript;

/**
 * 幂等 token 服务：发放与一次性消费。
 * <p>
 * token 以 Redis 存储，key 结构为 {@code yy:idempotent:token:{app}:{scene}:{userId}:{token}}，
 * value 为 {@code userId|签发时间戳}（消费时校验归属，并据时间戳判断是否脚本秒提交）。
 * 发放时带 TTL，消费时用 Lua 脚本原子完成「校验归属 + 最小间隔判断 + 删除」，
 * 避免并发下同一 token 被重复放行。
 */
public class IdempotentService {

	/** value 中 userId 与签发时间戳的分隔符 */
	private static final String VALUE_SEPARATOR = "|";

	/**
	 * Lua 脚本：原子完成「校验 + 最小间隔判断 + 删除」，返回码区分结果。
	 * <ul>
	 *   <li>1  = 校验通过，已删除，放行</li>
	 *   <li>0  = token 不存在（已被消费/过期）或归属不匹配</li>
	 *   <li>-1 = 命中最小消费间隔，脚本秒提交，拒绝</li>
	 * </ul>
	 * value 格式为 {@code userId|issuedAt}。用「先 GET 再 DEL」的两步非原子操作在并发下会
	 * 两个请求都拿到 token、双双放行，因此必须用脚本保证「校验 + 删除」原子。
	 */
	private static final DefaultRedisScript<Long> CONSUME_SCRIPT = new DefaultRedisScript<>(
			"local v = redis.call('GET', KEYS[1]) " +
			"if not v then return 0 end " +
			"local sep = string.find(v, '|') " +
			"if not sep then return 0 end " +
			"local uid = string.sub(v, 1, sep - 1) " +
			"local issuedAt = tonumber(string.sub(v, sep + 1)) " +
			"if uid ~= ARGV[1] then return 0 end " +
			"local minInterval = tonumber(ARGV[2]) " +
			"if minInterval and minInterval > 0 and issuedAt then " +
			"  local now = tonumber(ARGV[3]) " +
			"  if now and (now - issuedAt) < minInterval then return -1 end " +
			"end " +
			"redis.call('DEL', KEYS[1]) " +
			"return 1",
			Long.class);

	private final IdempotentProperties properties;

	public IdempotentService(IdempotentProperties properties) {
		this.properties = properties;
	}

	/**
	 * 发放一次性幂等 token（要求已登录，绑定当前用户）。
	 *
	 * @param userId 当前登录用户 ID
	 * @param scene  幂等场景标识
	 * @return 随机 token 字符串
	 */
	public String issueToken(long userId, String scene) {
		String token = UUID.randomUUID().toString().replace("-", "");
		String key = RedisKeys.calcIdempotentTokenKey(Env.getAppName(), scene, userId, token);
		// value 存 userId|签发时间戳：消费时校验归属 + 判断脚本秒提交
		String value = userId + VALUE_SEPARATOR + System.currentTimeMillis() / 1000;
		RedisUtil.opsForValue().set(key, value,
				java.time.Duration.ofSeconds(properties.getTokenTtl()));
		return token;
	}

	/**
	 * 消费 token（一次性）。
	 * <p>
	 * 校验 token 是否存在且归属当前用户、且未命中最小消费间隔，命中则原子删除并放行；
	 * 否则说明 token 已被消费（重复提交）、非法、或脚本秒提交，抛出 {@link BusinessFaultException}（业务码 409001）拦截。
	 *
	 * @param userId      当前登录用户 ID
	 * @param scene       幂等场景标识
	 * @param token       调用方携带的 token
	 * @param minInterval 最小消费间隔（秒），由 {@code @Idempotent} 注解按场景传入；0 表示不启用
	 * @throws BusinessFaultException 重复提交、token 非法或脚本秒提交（业务码 409001）
	 */
	public void consumeToken(long userId, String scene, String token, long minInterval) {
		AssertBusiness.assertTrueWithCode(token != null && !token.isBlank(),
				GenericErrorCode.CONFLICT, BaseI18nKey.IDEMPOTENT_TOKEN_MISSING);
		String key = RedisKeys.calcIdempotentTokenKey(Env.getAppName(), scene, userId, token);
		Long result = RedisUtil.template().execute(CONSUME_SCRIPT, List.of(key),
				String.valueOf(userId),
				String.valueOf(minInterval),
				String.valueOf(System.currentTimeMillis() / 1000));
		AssertBusiness.assertTrueWithCode(result != null && result != 0L,
				GenericErrorCode.CONFLICT, BaseI18nKey.IDEMPOTENT_DUPLICATE_SUBMIT);
		if (result == -1L) {
			throw BusinessFaultException.withKey(GenericErrorCode.CONFLICT, BaseI18nKey.IDEMPOTENT_TOO_FAST);
		}
	}
}

package com.youyu.auth.api.model;

/**
 * 认证业务 Redis Key
 *
 * @since 2026/4/22
 */
public interface AuthRedisKey {

	String SPLIT = ":";

	/**
	 * 用户登录的设备是否被退出
	 * <p>
	 * key = user:login:${userType}:${identityId}:${deviceId}
	 * <p>
	 * value = exit
	 * <p>
	 * ttl: refreshTokenTtl * 2
	 */
	String USER_LOGIN_DEVICEID = "user:login:";

	/**
	 * @see AuthRedisKey#USER_LOGIN_DEVICEID
	 */
	static String calcDeviceKey(Long identityId, Integer userType, String deviceId) {
		return AuthRedisKey.USER_LOGIN_DEVICEID + userType + AuthRedisKey.SPLIT + identityId + AuthRedisKey.SPLIT + deviceId;
	}

	/**
	 * 用户禁用
	 * <p>
	 * key = user:disabled:${userType}:${identityId}
	 * <p>
	 * value = "禁用原因|disabled"
	 */
	String USER_DISABLE = "user:disabled:";
	/**
	 * @see AuthRedisKey#USER_DISABLE
	 */
	static String calcUserDisableKey(Long identityId, Integer userType) {
		return AuthRedisKey.USER_DISABLE + userType + AuthRedisKey.SPLIT + identityId;
	}

	// ==================== 在线状态管理 ====================

	/**
	 * 用户在线状态（按用户维度，不区分设备）
	 * <p>
	 * key = user:presence:${userType}:${identityId}
	 * <p>
	 * value = 最后活跃时间戳（毫秒）
	 * <p>
	 * ttl = accessTokenTtl + 60s = 16分钟
	 * <p>
	 * 更新时机：刷新 Token 时（每15分钟）
	 */
	String USER_PRESENCE = "user:presence:";

	/**
	 * @see AuthRedisKey#USER_PRESENCE
	 */
	static String calcPresenceKey(Long identityId, Integer userType) {
		return AuthRedisKey.USER_PRESENCE + userType + AuthRedisKey.SPLIT + identityId;
	}

	// ==================== 登录防暴力破解 ====================

	/**
	 * 登录失败计数（按身份维度，防暴力破解）
	 * <p>
	 * key = user:login-fail:${userType}:${identityId}
	 * <p>
	 * value = 失败次数（int）
	 * <p>
	 * ttl = 锁定窗口（秒），登录成功或窗口过期后清零
	 */
	String USER_LOGIN_FAIL = "user:login-fail:";

	/**
	 * @see AuthRedisKey#USER_LOGIN_FAIL
	 */
	static String calcLoginFailKey(Long identityId, Integer userType) {
		return AuthRedisKey.USER_LOGIN_FAIL + userType + AuthRedisKey.SPLIT + identityId;
	}

	/**
	 * 账号临时锁定标记（登录失败达到阈值后锁定）
	 * <p>
	 * key = user:login-lock:${userType}:${identityId}
	 * <p>
	 * value = 锁定原因/剩余描述
	 * <p>
	 * ttl = 锁定时长（秒）
	 */
	String USER_LOGIN_LOCK = "user:login-lock:";

	/**
	 * @see AuthRedisKey#USER_LOGIN_LOCK
	 */
	static String calcLoginLockKey(Long identityId, Integer userType) {
		return AuthRedisKey.USER_LOGIN_LOCK + userType + AuthRedisKey.SPLIT + identityId;
	}

	/**
	 * 登录失败计数（按 IP 维度，用于「用户不存在」这类拿不到账号标识的失败）
	 * <p>
	 * key = user:login-fail-ip:${ip}
	 * <p>
	 * value = 失败次数（int）
	 * <p>
	 * ttl = 锁定窗口（秒）
	 */
	String USER_LOGIN_FAIL_IP = "user:login-fail-ip:";

	/**
	 * @see AuthRedisKey#USER_LOGIN_FAIL_IP
	 */
	static String calcLoginFailIpKey(String ip) {
		return AuthRedisKey.USER_LOGIN_FAIL_IP + ip;
	}

	/**
	 * IP 临时锁定标记（「用户不存在」失败达到阈值后按 IP 锁定，防止枚举用户名）
	 * <p>
	 * key = user:login-lock-ip:${ip}
	 * <p>
	 * value = locked
	 * <p>
	 * ttl = 锁定时长（秒）
	 */
	String USER_LOGIN_LOCK_IP = "user:login-lock-ip:";

	/**
	 * @see AuthRedisKey#USER_LOGIN_LOCK_IP
	 */
	static String calcLoginLockIpKey(String ip) {
		return AuthRedisKey.USER_LOGIN_LOCK_IP + ip;
	}

	// ==================== 短信验证码 ====================

	/**
	 * 登录场景的验证码标识
	 * <p>
	 * key 里带 scene 是为了让不同用途的验证码互不覆盖（登录码不能拿去改密码）。
	 * 新增场景（注册 / 重置密码）时传另一个值即可，不需要改 key 结构。
	 */
	String SMS_SCENE_LOGIN = "login";

	/**
	 * 短信验证码值
	 * <p>
	 * key = auth:sms:code:${scene}:${phone}
	 * <p>
	 * value = 验证码
	 * <p>
	 * ttl = 验证码有效期（默认 5 分钟），校验成功后立即删除（一次性）
	 */
	String SMS_CODE = "auth:sms:code:";

	/**
	 * @see AuthRedisKey#SMS_CODE
	 */
	static String calcSmsCodeKey(String scene, String phone) {
		return AuthRedisKey.SMS_CODE + scene + AuthRedisKey.SPLIT + phone;
	}

	/**
	 * 发送冷却（同一个号 N 秒内只放一次）
	 * <p>
	 * key = auth:sms:cooldown:${scene}:${phone}
	 * <p>
	 * value = 1
	 * <p>
	 * ttl = 冷却时长（默认 60 秒），失败时用剩余 TTL 告诉前端还要等几秒
	 */
	String SMS_CODE_COOLDOWN = "auth:sms:cooldown:";

	/**
	 * @see AuthRedisKey#SMS_CODE_COOLDOWN
	 */
	static String calcSmsCooldownKey(String scene, String phone) {
		return AuthRedisKey.SMS_CODE_COOLDOWN + scene + AuthRedisKey.SPLIT + phone;
	}

	/**
	 * 验证码校验失败计数（达到阈值即锁定，直到 key 过期）
	 * <p>
	 * key = auth:sms:fail:${scene}:${phone}
	 * <p>
	 * value = 失败次数
	 * <p>
	 * ttl = 锁定时长（默认 30 分钟），首次失败时写入，窗口内累加
	 */
	String SMS_CODE_FAIL = "auth:sms:fail:";

	/**
	 * @see AuthRedisKey#SMS_CODE_FAIL
	 */
	static String calcSmsFailKey(String scene, String phone) {
		return AuthRedisKey.SMS_CODE_FAIL + scene + AuthRedisKey.SPLIT + phone;
	}

}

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

}

package com.youyu.auth.domain.model;

import java.time.LocalDateTime;

import lombok.Getter;

/**
 * 登录日志（只增不改）
 * <p>
 * 记录每一次登录尝试的结果，成功与失败都落一条：
 * <ul>
 *   <li>成功：用于「谁在什么时候从哪个 IP 登录过」的审计</li>
 *   <li>失败：用于暴力破解排查与异常登录告警</li>
 * </ul>
 * 用户不存在时 {@code identityId} / {@code userId} 为空，只保留尝试的登录名（已脱敏）。
 */
@Getter
public class LoginLog {

    private Long id;
    private Long identityId;
    private Long userId;
    private String username;
    private Integer userType;
    private String loginType;
    /** 终端类型 code（见 TerminalType），客户端上报 */
    private String clientType;
    private Boolean success;
    private String failReason;
    private String ip;
    private String userAgent;
    private String deviceUniqueId;
    private LocalDateTime loginTime;

    /**
     * 一条成功的登录记录
     */
    public static LoginLog success(Long identityId, Long userId, String username, Integer userType,
                                   String loginType, String clientType,
                                   String ip, String userAgent, String deviceUniqueId) {
        LoginLog log = new LoginLog();
        log.identityId = identityId;
        log.userId = userId;
        log.username = username;
        log.userType = userType;
        log.loginType = loginType;
        log.clientType = clientType;
        log.success = true;
        log.ip = ip;
        log.userAgent = userAgent;
        log.deviceUniqueId = deviceUniqueId;
        log.loginTime = LocalDateTime.now();
        return log;
    }

    /**
     * 一条失败的登录记录
     * <p>
     * {@code identityId} 可为空：账号不存在时拿不到身份，只能记登录名与来源 IP。
     */
    public static LoginLog failure(Long identityId, Long userId, String username, Integer userType,
                                   String loginType, String clientType, String failReason,
                                   String ip, String userAgent, String deviceUniqueId) {
        LoginLog log = new LoginLog();
        log.identityId = identityId;
        log.userId = userId;
        log.username = username;
        log.userType = userType;
        log.loginType = loginType;
        log.clientType = clientType;
        log.success = false;
        log.failReason = failReason;
        log.ip = ip;
        log.userAgent = userAgent;
        log.deviceUniqueId = deviceUniqueId;
        log.loginTime = LocalDateTime.now();
        return log;
    }

    /**
     * 从数据库恢复
     */
    public static LoginLog restore(Long id, Long identityId, Long userId, String username, Integer userType,
                                   String loginType, String clientType, Boolean success, String failReason,
                                   String ip, String userAgent, String deviceUniqueId, LocalDateTime loginTime) {
        LoginLog log = new LoginLog();
        log.id = id;
        log.identityId = identityId;
        log.userId = userId;
        log.username = username;
        log.userType = userType;
        log.loginType = loginType;
        log.clientType = clientType;
        log.success = success;
        log.failReason = failReason;
        log.ip = ip;
        log.userAgent = userAgent;
        log.deviceUniqueId = deviceUniqueId;
        log.loginTime = loginTime;
        return log;
    }
}

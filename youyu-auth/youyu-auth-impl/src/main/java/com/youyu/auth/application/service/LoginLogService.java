package com.youyu.auth.application.service;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.youyu.auth.domain.model.LoginLog;
import com.youyu.auth.domain.repository.LoginLogRepository;
import com.youyu.auth.infrastructure.persistence.entity.LoginLogDO;
import com.youyu.framework.warn.core.MsgWarnChannel;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 登录日志服务
 * <p>
 * <b>为什么单独一个 Bean 且用 {@link Propagation#REQUIRES_NEW}</b>：
 * 登录失败时 {@code LoginApplicationService#login} 会抛异常回滚它自己的事务，
 * 如果日志写在同一个事务里，恰恰「最需要留痕的失败记录」会被一起回滚掉。
 * 独立事务提交后，外层怎么滚都不影响日志。
 * <p>
 * 异常登录告警：窗口内同一账号（账号不存在时按登录名）失败次数<b>恰好</b>达到阈值时发一次，
 * 靠「恰好等于」而不是「大于等于」避免每次失败都发一条。去重还叠了一层
 * {@code MsgWarnChannel} 自带的去重窗口。
 */
@Slf4j
@Service
public class LoginLogService {

    /** 失败原因：账号不存在 */
    public static final String REASON_USER_NOT_FOUND = "用户不存在";
    /** 失败原因：密码错误 */
    public static final String REASON_BAD_CREDENTIALS = "用户名或密码错误";
    /** 失败原因：账号被禁用 */
    public static final String REASON_DISABLED = "账号已被禁用";
    /** 失败原因：失败次数过多被临时锁定 */
    public static final String REASON_LOCKED = "账号临时锁定";

    private final LoginLogRepository loginLogRepository;
    private final ObjectProvider<MsgWarnChannel> warnChannelProvider;

    /** 告警阈值：窗口内失败次数达到该值时告警 */
    @Value("${auth.login-alert.failure-threshold:10}")
    private int alertFailureThreshold;

    /** 告警统计窗口（秒） */
    @Value("${auth.login-alert.window-seconds:600}")
    private long alertWindowSeconds;

    public LoginLogService(LoginLogRepository loginLogRepository,
                           ObjectProvider<MsgWarnChannel> warnChannelProvider) {
        this.loginLogRepository = loginLogRepository;
        this.warnChannelProvider = warnChannelProvider;
    }

    /**
     * 记录一次成功登录（独立事务）
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordSuccess(Long identityId, Long userId, String username, Integer userType,
                              String loginType, String clientType,
                              String ip, String userAgent, String deviceUniqueId) {
        saveQuietly(LoginLog.success(identityId, userId, username, userType,
                loginType, clientType, ip, userAgent, deviceUniqueId));
    }

    /**
     * 记录一次失败登录（独立事务），并在达到阈值时触发告警
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordFailure(@Nullable Long identityId, @Nullable Long userId, String username, Integer userType,
                              String loginType, String clientType, String failReason,
                              String ip, String userAgent, String deviceUniqueId) {
        saveQuietly(LoginLog.failure(identityId, userId, username, userType,
                loginType, clientType, failReason, ip, userAgent, deviceUniqueId));
        try {
            maybeAlert(identityId, username, ip, userAgent);
        } catch (RuntimeException e) {
            // 告警失败不能影响登录主流程
            log.warn("异常登录告警发送失败，username: {}", username, e);
        }
    }

    /**
     * 分页查询登录日志（管理端）
     */
    public Page<LoginLog> findPage(Page<LoginLogDO> page, String username, String ip, Boolean success,
                                   LocalDateTime startTime, LocalDateTime endTime) {
        return loginLogRepository.findPage(page, username, ip, success, startTime, endTime);
    }

    /**
     * 写日志本身失败也不能让登录流程 500：日志是旁路能力
     */
    private void saveQuietly(LoginLog loginLog) {
        try {
            loginLogRepository.save(loginLog);
        } catch (RuntimeException e) {
            log.error("写登录日志失败，username: {}", loginLog.getUsername(), e);
        }
    }

    /**
     * 窗口内失败次数恰达阈值 → 发一条告警
     */
    private void maybeAlert(@Nullable Long identityId, String username, String ip, String userAgent) {
        if (alertFailureThreshold <= 0) {
            return;
        }
        LocalDateTime since = LocalDateTime.now().minusSeconds(alertWindowSeconds);
        long failures = loginLogRepository.countFailures(identityId, username, since);
        if (failures != alertFailureThreshold) {
            return;
        }
        MsgWarnChannel channel = warnChannelProvider.getIfAvailable();
        if (channel == null) {
            log.debug("未配置告警通道，跳过异常登录告警，username: {}", username);
            return;
        }
        String msg = String.format(
                "【异常登录告警】账号 %s 在 %d 分钟内登录失败 %d 次，请确认是否被暴力破解。\n最近来源 IP：%s\nUser-Agent：%s",
                username, alertWindowSeconds / 60, failures, ip, abbreviate(userAgent));
        channel.sendBugMsgAsync(msg, false);
        log.warn("已发送异常登录告警，username: {}, failures: {}", username, failures);
    }

    private String abbreviate(@Nullable String userAgent) {
        if (userAgent == null) {
            return "-";
        }
        return userAgent.length() <= 120 ? userAgent : userAgent.substring(0, 120) + "...";
    }
}

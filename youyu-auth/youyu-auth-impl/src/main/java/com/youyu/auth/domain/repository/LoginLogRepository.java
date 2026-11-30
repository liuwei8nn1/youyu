package com.youyu.auth.domain.repository;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.youyu.auth.domain.model.LoginLog;
import com.youyu.auth.infrastructure.persistence.entity.LoginLogDO;

/**
 * 登录日志仓储
 */
public interface LoginLogRepository {

    /**
     * 追加一条日志
     */
    void save(LoginLog log);

    /**
     * 分页查询
     *
     * @param page      分页参数
     * @param username  登录名，模糊匹配，可为空
     * @param ip        来源 IP，模糊匹配，可为空
     * @param success   是否成功，为空表示不限
     * @param startTime 起始时间，可为空
     * @param endTime   结束时间，可为空
     */
    Page<LoginLog> findPage(Page<LoginLogDO> page, String username, String ip, Boolean success,
                            LocalDateTime startTime, LocalDateTime endTime);

    /**
     * 统计窗口内某账号的失败次数（用于异常登录告警判定）
     */
    long countFailures(Long identityId, String username, LocalDateTime since);
}

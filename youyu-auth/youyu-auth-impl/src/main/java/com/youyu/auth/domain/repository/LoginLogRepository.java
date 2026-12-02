package com.youyu.auth.domain.repository;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.youyu.auth.domain.model.LoginLog;
import com.youyu.auth.domain.query.LoginLogQuery;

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
     * @param page  分页参数
     * @param query 查询条件
     */
    Page<LoginLog> findPage(Page<?> page, LoginLogQuery query);

    /**
     * 统计窗口内某账号的失败次数（用于异常登录告警判定）
     */
    long countFailures(Long identityId, String username, LocalDateTime since);
}

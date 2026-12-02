package com.youyu.auth.domain.query;

import java.time.LocalDateTime;

/**
 * 登录日志分页查询条件。
 */
public record LoginLogQuery(String username,
                            String ip,
                            Boolean success,
                            LocalDateTime startTime,
                            LocalDateTime endTime) {
}

package com.youyu.basics.domain.message.query;

import java.time.LocalDateTime;

/**
 * 管理端消息分页查询条件（领域层 record）。
 */
public record MessagePageQuery(
        Integer messageKind,
        Integer category,
        Integer status,
        Integer targetUserType,
        String title,
        LocalDateTime startTime,
        LocalDateTime endTime
) {
}

package com.youyu.basics.domain.operlog.query;

import java.time.LocalDateTime;

/**
 * 操作日志查询对象（领域层，供仓储分页查询；分页参数由方法签名透传）。
 */
public record OperLogQuery(
        String module,
        Long operatorId,
        Integer operatorType,
        Integer status,
        String ip,
        LocalDateTime startTime,
        LocalDateTime endTime
) {
}

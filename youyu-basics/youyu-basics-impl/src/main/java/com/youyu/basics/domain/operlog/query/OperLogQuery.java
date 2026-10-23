package com.youyu.basics.domain.operlog.query;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 操作日志查询对象（领域层，供仓储分页查询；分页参数由方法签名透传）。
 */
@Data
public class OperLogQuery {

    /** 业务模块（精确匹配，可空） */
    private String module;

    /** 操作人身份ID（精确匹配，可空） */
    private Long operatorId;

    /** 操作人类型（可空） */
    private Integer operatorType;

    /** 状态：1成功 0失败（可空） */
    private Integer status;

    /** 操作 IP（精确匹配，可空） */
    private String ip;

    /** 操作发生时间下限（可空） */
    private LocalDateTime startTime;

    /** 操作发生时间上限（可空） */
    private LocalDateTime endTime;
}

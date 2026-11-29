package com.youyu.basics.interfaces.operlog.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 操作日志查询结果 VO。
 * <p>
 * 主键 / 操作人 / 商户 ID 统一用 String 返回，避免前端 JS 大整数精度丢失。
 */
@Data
public class OperLogVO {

    private String id;

    private String module;

    private String operation;

    private String method;

    private String requestMethod;

    private String requestUri;

    /** 操作人身份ID（yy_user_identity.id） */
    private String operatorId;

    private Integer operatorType;

    /** 操作人名称快照 */
    private String operatorName;

    /** 操作人所属商户ID（平台员工为 0，顾客为空） */
    private String merchantId;

    private String params;

    private String traceId;

    private String ip;

    /** 操作发生时间（非落库时间） */
    private LocalDateTime operTime;

    private Integer status;

    private String errorMsg;

    private Long costTime;

    private LocalDateTime createTime;
}

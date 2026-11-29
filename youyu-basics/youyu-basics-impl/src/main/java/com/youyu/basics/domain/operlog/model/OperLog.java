package com.youyu.basics.domain.operlog.model;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 操作日志（审计记录）。
 * <p>
 * 审计日志是「已经发生的事实」，没有业务不变量与状态流转，因此不按充血聚合根建模，
 * 只作为领域层的数据载体，供应用层与仓储使用。DO ↔ 模型互转在 persistence 层完成。
 */
@Data
public class OperLog {

    /** 主键 */
    private Long id;

    /** 业务模块（如 user / order / product） */
    private String module;

    /** 操作描述 */
    private String operation;

    /** 调用方法（类名.方法名） */
    private String method;

    /** HTTP 方法 */
    private String requestMethod;

    /** 请求地址 */
    private String requestUri;

    /** 操作人身份ID（yy_user_identity.id） */
    private Long operatorId;

    /** 操作人类型（0未知 / 1顾客 / 2员工） */
    private Integer operatorType;

    /** 操作人名称快照 */
    private String operatorName;

    /** 操作人所属商户ID（平台员工为 0，顾客为 null） */
    private Long merchantId;

    /** 请求参数（脱敏后的序列化字符串） */
    private String params;

    /** 根 TraceId */
    private String traceId;

    /** 操作 IP */
    private String ip;

    /** 操作发生时间（业务侧产生消息的时间，非落库时间） */
    private LocalDateTime operTime;

    /** 状态：1成功 0失败 */
    private Integer status;

    /** 失败信息 */
    private String errorMsg;

    /** 耗时（毫秒） */
    private Long costTime;

    /** 落库时间 */
    private LocalDateTime createTime;
}

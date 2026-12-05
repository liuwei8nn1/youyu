package com.youyu.basics.interfaces.operlog.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 操作日志查询结果 VO。
 * <p>
 * 主键 / 操作人 / 商户 ID 统一用 String 返回，避免前端 JS 大整数精度丢失。
 */
@Data
@Schema(description = "操作日志查询结果 VO")
public class OperLogVO {

    @Schema(description = "日志ID")
    private String id;

    @Schema(description = "业务模块")
    private String module;

    @Schema(description = "操作")
    private String operation;

    @Schema(description = "后端方法")
    private String method;

    @Schema(description = "HTTP 方法")
    private String requestMethod;

    @Schema(description = "请求路径")
    private String requestUri;

    /** 操作人身份ID（yy_user_identity.id） */
    @Schema(description = "操作人身份ID（yy_user_identity.id）")
    private String operatorId;

    @Schema(description = "操作人类型（0-未知 1-顾客 2-员工）", allowableValues = {"0", "1", "2"})
    private Integer operatorType;

    /** 操作人名称快照 */
    @Schema(description = "操作人名称快照")
    private String operatorName;

    /** 操作人所属商户ID（平台员工为 0，顾客为空） */
    @Schema(description = "操作人所属商户ID（平台员工为 0）")
    private String merchantId;

    @Schema(description = "请求参数")
    private String params;

    @Schema(description = "链路追踪ID")
    private String traceId;

    @Schema(description = "操作IP")
    private String ip;

    /** 操作发生时间（非落库时间） */
    @Schema(description = "操作发生时间")
    private LocalDateTime operTime;

    @Schema(description = "操作状态（1-成功 0-失败）")
    private Integer status;

    @Schema(description = "错误信息")
    private String errorMsg;

    @Schema(description = "耗时（毫秒）")
    private Long costTime;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;
}

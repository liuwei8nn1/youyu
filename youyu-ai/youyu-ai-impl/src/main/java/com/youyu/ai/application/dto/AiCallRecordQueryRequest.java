package com.youyu.ai.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * AI 调用账本分页查询条件（管理端只读观测）。
 */
@Data
@Schema(description = "AI 调用账本分页查询条件")
public class AiCallRecordQueryRequest {

    @Schema(description = "用户 ID")
    private Long userId;

    @Schema(description = "会话 ID")
    private Long conversationId;

    @Schema(description = "轮次 ID")
    private Long turnId;

    @Schema(description = "场景编码")
    private String sceneCode;

    @Schema(description = "提供商编码")
    private String providerCode;

    @Schema(description = "调用类型：chat / summary / plan / embedding / polish / generate")
    private String callType;

    @Schema(description = "模型编码（模糊）")
    private String model;

    @Schema(description = "状态：0-失败 1-成功 2-运行中 3-部分")
    private Integer status;

    @Schema(description = "链路 TraceId（精确）")
    private String traceId;

    @Schema(description = "创建时间起（含）")
    private LocalDateTime startTime;

    @Schema(description = "创建时间止（含）")
    private LocalDateTime endTime;
}
package com.youyu.ai.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * AI 会话追踪分页查询条件（管理端只读观测）。
 */
@Data
@Schema(description = "AI 会话追踪分页查询条件")
public class AiConversationQueryRequest {

    @Schema(description = "用户 ID")
    private Long userId;

    @Schema(description = "会话标题关键字（模糊）")
    private String keyword;

    @Schema(description = "状态：1-正常 0-已删除")
    private Integer status;

    @Schema(description = "创建时间起（含）")
    private LocalDateTime startTime;

    @Schema(description = "创建时间止（含）")
    private LocalDateTime endTime;
}
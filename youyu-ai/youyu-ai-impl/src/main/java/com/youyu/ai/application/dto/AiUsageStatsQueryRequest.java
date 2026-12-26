package com.youyu.ai.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDate;

/**
 * AI 用量日统计分页查询条件（管理端只读观测）。
 */
@Data
@Schema(description = "AI 用量日统计分页查询条件")
public class AiUsageStatsQueryRequest {

    @Schema(description = "用户 ID")
    private Long userId;

    @Schema(description = "场景编码")
    private String sceneCode;

    @Schema(description = "统计日期起（含）")
    private LocalDate startDate;

    @Schema(description = "统计日期止（含）")
    private LocalDate endDate;
}
package com.youyu.ai.domain.query;

import java.time.LocalDate;

/**
 * AI 用量日统计列表查询条件（管理端只读观测）。
 */
public record AiUsageStatsQuery(Long userId, String sceneCode, LocalDate startDate, LocalDate endDate) {
}
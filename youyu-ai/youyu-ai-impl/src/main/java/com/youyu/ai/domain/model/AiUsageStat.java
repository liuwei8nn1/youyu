package com.youyu.ai.domain.model;

import lombok.Getter;

import java.time.LocalDate;

/**
 * AI 用量日统计（派生数据）：按用户 × 场景 × 日期聚合调用账本。
 */
@Getter
public class AiUsageStat {

    private final Long userId;
    private final String sceneCode;
    private final LocalDate statDate;
    private final int callCount;
    private final int successCount;
    private final int failCount;
    private final int promptTokens;
    private final int completionTokens;
    private final int totalTokens;
    private final long costMicros;
    private final long totalProcessingTimeMs;

    public AiUsageStat(Long userId, String sceneCode, LocalDate statDate, int callCount, int successCount,
                       int failCount, int promptTokens, int completionTokens, int totalTokens,
                       long costMicros, long totalProcessingTimeMs) {
        this.userId = userId;
        this.sceneCode = sceneCode;
        this.statDate = statDate;
        this.callCount = callCount;
        this.successCount = successCount;
        this.failCount = failCount;
        this.promptTokens = promptTokens;
        this.completionTokens = completionTokens;
        this.totalTokens = totalTokens;
        this.costMicros = costMicros;
        this.totalProcessingTimeMs = totalProcessingTimeMs;
    }
}
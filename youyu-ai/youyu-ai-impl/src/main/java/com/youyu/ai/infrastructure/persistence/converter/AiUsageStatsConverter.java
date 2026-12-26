package com.youyu.ai.infrastructure.persistence.converter;

import com.youyu.ai.domain.model.AiUsageStat;
import com.youyu.ai.infrastructure.persistence.entity.AiUsageStatsDO;

/**
 * AI 用量日统计 领域模型 ↔ 持久化对象。
 */
public final class AiUsageStatsConverter {

    private AiUsageStatsConverter() {
    }

    public static AiUsageStat toDomain(AiUsageStatsDO entity) {
        if (entity == null) {
            return null;
        }
        return new AiUsageStat(entity.getUserId() == null ? 0L : entity.getUserId(), entity.getSceneCode(),
                entity.getStatDate(),
                entity.getCallCount() == null ? 0 : entity.getCallCount(),
                entity.getSuccessCount() == null ? 0 : entity.getSuccessCount(),
                entity.getFailCount() == null ? 0 : entity.getFailCount(),
                entity.getPromptTokens() == null ? 0 : entity.getPromptTokens(),
                entity.getCompletionTokens() == null ? 0 : entity.getCompletionTokens(),
                entity.getTotalTokens() == null ? 0 : entity.getTotalTokens(),
                entity.getCostMicros() == null ? 0L : entity.getCostMicros(),
                entity.getTotalProcessingTimeMs() == null ? 0L : entity.getTotalProcessingTimeMs());
    }
}
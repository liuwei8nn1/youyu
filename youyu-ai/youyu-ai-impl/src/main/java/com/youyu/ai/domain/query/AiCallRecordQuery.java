package com.youyu.ai.domain.query;

import java.time.LocalDateTime;

/**
 * AI 调用账本列表查询条件（管理端只读观测）。
 */
public record AiCallRecordQuery(Long userId, Long conversationId, Long turnId, String sceneCode,
                                String providerCode, String callType, String model, Integer status,
                                String traceId, LocalDateTime startTime, LocalDateTime endTime) {
}
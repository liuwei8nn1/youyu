package com.youyu.ai.infrastructure.persistence.converter;

import com.youyu.ai.domain.model.AiCallRecord;
import com.youyu.ai.infrastructure.persistence.entity.AiCallRecordDO;

/**
 * AI 调用记录 领域模型 → 持久化对象。
 * <p>
 * 手写而不是 MapStruct 自动映射：领域对象是不可变值对象，DO 侧的 {@code status} /
 * {@code totalTokens} / 匿名用户 0 都是派生或约定值，需要在这里一次性装配。
 */
public final class AiCallRecordConverter {

    /** 匿名用户统一写 0：聚合时不会分裂成多行 */
    private static final long ANONYMOUS_USER_ID = 0L;

    private AiCallRecordConverter() {
    }

    public static AiCallRecordDO toDO(AiCallRecord record) {
        AiCallRecordDO entity = new AiCallRecordDO();
        entity.setConversationId(record.getConversationId());
        entity.setTurnId(record.getTurnId());
        entity.setUserId(record.getUserId() == null ? ANONYMOUS_USER_ID : record.getUserId());
        entity.setSceneCode(record.getSceneCode());
        entity.setProviderCode(record.getProviderCode());
        entity.setCallType(record.getCallType());
        entity.setModel(record.getModel());
        entity.setPromptTokens(record.getPromptTokens());
        entity.setCompletionTokens(record.getCompletionTokens());
        entity.setTotalTokens(record.totalTokens());
        entity.setCostMicros(record.getCostMicros());
        entity.setStatus(record.getStatus());
        entity.setErrorCode(record.getErrorCode());
        entity.setProcessingTimeMs(record.getProcessingTimeMs());
        entity.setRequestContent(record.getRequestContent());
        entity.setResponseContent(record.getResponseContent());
        entity.setTraceId(record.getTraceId());
        return entity;
    }

    public static AiCallRecord toDomain(AiCallRecordDO entity) {
        if (entity == null) {
            return null;
        }
        return AiCallRecord.restore(entity.getId(), entity.getCreateTime(),
                entity.getConversationId(), entity.getTurnId(), entity.getUserId(),
                entity.getSceneCode(), entity.getProviderCode(), entity.getCallType(), entity.getModel(),
                entity.getPromptTokens() == null ? 0 : entity.getPromptTokens(),
                entity.getCompletionTokens() == null ? 0 : entity.getCompletionTokens(),
                entity.getCostMicros() == null ? 0L : entity.getCostMicros(),
                entity.getStatus() == null ? AiCallRecord.STATUS_FAIL : entity.getStatus(),
                entity.getErrorCode(),
                entity.getProcessingTimeMs() == null ? 0L : entity.getProcessingTimeMs(),
                entity.getRequestContent(), entity.getResponseContent(), entity.getTraceId());
    }
}
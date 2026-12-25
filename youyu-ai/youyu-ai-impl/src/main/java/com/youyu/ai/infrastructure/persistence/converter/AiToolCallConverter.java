package com.youyu.ai.infrastructure.persistence.converter;

import com.youyu.ai.domain.model.AiToolCall;
import com.youyu.ai.infrastructure.persistence.entity.AiToolCallDO;

import java.util.Collections;
import java.util.List;

/**
 * AI 工具调用明细 领域模型 ↔ 持久化对象。
 */
public final class AiToolCallConverter {

    private AiToolCallConverter() {
    }

    public static AiToolCallDO toDO(AiToolCall call) {
        AiToolCallDO entity = new AiToolCallDO();
        entity.setId(call.getId());
        entity.setTurnId(call.getTurnId());
        entity.setConversationId(call.getConversationId());
        entity.setUserId(call.getUserId());
        entity.setCallIndex(call.getCallIndex());
        entity.setToolCallId(call.getToolCallId());
        entity.setToolName(call.getToolName());
        entity.setArguments(call.getArguments());
        entity.setResult(call.getResult());
        entity.setStatus(call.getStatus());
        entity.setErrorCode(call.getErrorCode());
        entity.setElapsedMs(call.getElapsedMs());
        return entity;
    }

    public static AiToolCall toDomain(AiToolCallDO entity) {
        return new AiToolCall(entity.getId(), entity.getTurnId(), entity.getConversationId(), entity.getUserId(),
                entity.getCallIndex() == null ? 0 : entity.getCallIndex(), entity.getToolCallId(),
                entity.getToolName(), entity.getArguments(), entity.getResult(),
                entity.getStatus() == null ? AiToolCall.STATUS_FAIL : entity.getStatus(),
                entity.getErrorCode(),
                entity.getElapsedMs() == null ? 0L : entity.getElapsedMs(), entity.getCreateTime());
    }

    public static List<AiToolCall> toDomain(List<AiToolCallDO> entities) {
        if (entities == null || entities.isEmpty()) {
            return Collections.emptyList();
        }
        return entities.stream().map(AiToolCallConverter::toDomain).toList();
    }
}
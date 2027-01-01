package com.youyu.ai.infrastructure.persistence.converter;

import com.youyu.ai.domain.model.ChatTurn;
import com.youyu.ai.infrastructure.persistence.entity.AiTurnDO;

/**
 * AI 会话轮次 领域模型 ↔ 持久化对象。
 */
public final class AiTurnConverter {

    private AiTurnConverter() {
    }

    public static ChatTurn toDomain(AiTurnDO entity) {
        if (entity == null) {
            return null;
        }
        return new ChatTurn(entity.getId(), entity.getConversationId(), entity.getUserId(),
                entity.getStatus() == null ? ChatTurn.STATUS_RUNNING : entity.getStatus(),
                entity.getErrorCode(), entity.getIntent(),
                entity.getNeedRetrieval() != null && entity.getNeedRetrieval() == 1,
                entity.getRewrittenQuery(), entity.getKeywords(), entity.getDegradedCode(),
                entity.getRetrievalMode(), entity.getLexicalStrategy(), entity.getQueryTokens(),
                entity.getEmbeddingModel(),
                entity.getLexicalAvailable() != null && entity.getLexicalAvailable() == 1,
                entity.getVectorAvailable() != null && entity.getVectorAvailable() == 1,
                entity.getRetrievalElapsedMs() == null ? 0L : entity.getRetrievalElapsedMs(),
                entity.getSelectedChunks(), entity.getCandidateChunks(), entity.getContextSnapshot(),
                entity.getTraceId(), entity.getCreateTime());
    }
}
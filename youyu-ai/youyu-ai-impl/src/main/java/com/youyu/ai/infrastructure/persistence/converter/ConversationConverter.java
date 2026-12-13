package com.youyu.ai.infrastructure.persistence.converter;

import com.youyu.ai.domain.model.Conversation;
import com.youyu.ai.infrastructure.persistence.entity.ConversationDO;

/**
 * 会话 领域模型 ↔ 持久化对象（手写，保持领域模型不可变）。
 */
public final class ConversationConverter {

    private ConversationConverter() {
    }

    public static ConversationDO toDO(Conversation conversation) {
        ConversationDO entity = new ConversationDO();
        entity.setId(conversation.getId());
        entity.setUserId(conversation.getUserId());
        entity.setTitle(conversation.getTitle());
        entity.setStatus(conversation.getStatus());
        entity.setTurnCount(conversation.getTurnCount());
        entity.setSummary(conversation.getSummary());
        entity.setLastMessageAt(conversation.getLastMessageAt());
        return entity;
    }

    public static Conversation toDomain(ConversationDO entity) {
        if (entity == null) {
            return null;
        }
        return new Conversation(entity.getId(), entity.getUserId(), entity.getTitle(), entity.getStatus(),
                entity.getTurnCount() == null ? 0 : entity.getTurnCount(), entity.getSummary(),
                entity.getLastMessageAt(), entity.getCreateTime(), entity.getUpdateTime());
    }
}

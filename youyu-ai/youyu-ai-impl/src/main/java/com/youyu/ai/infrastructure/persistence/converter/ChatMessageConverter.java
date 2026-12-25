package com.youyu.ai.infrastructure.persistence.converter;

import com.youyu.ai.domain.model.ChatMessage;
import com.youyu.ai.infrastructure.persistence.entity.ChatMessageDO;

import java.util.Collections;
import java.util.List;

/**
 * 消息 领域模型 ↔ 持久化对象。
 */
public final class ChatMessageConverter {

    private ChatMessageConverter() {
    }

    public static ChatMessageDO toDO(ChatMessage message) {
        ChatMessageDO entity = new ChatMessageDO();
        entity.setId(message.getId());
        entity.setConversationId(message.getConversationId());
        entity.setUserId(message.getUserId());
        entity.setTurnId(message.getTurnId());
        entity.setRole(message.getRole());
        entity.setContent(message.getContent());
        entity.setReasoningContent(message.getReasoningContent());
        entity.setProductId(message.getProductId());
        entity.setSources(message.getSources());
        entity.setPromptTokens(message.getPromptTokens());
        entity.setCompletionTokens(message.getCompletionTokens());
        entity.setProcessingTimeMs(message.getProcessingTimeMs());
        return entity;
    }

    public static ChatMessage toDomain(ChatMessageDO entity) {
        return new ChatMessage(entity.getId(), entity.getConversationId(), entity.getUserId(), entity.getTurnId(),
                entity.getRole(), entity.getContent(), entity.getReasoningContent(), entity.getProductId(),
                entity.getSources(),
                entity.getPromptTokens() == null ? 0 : entity.getPromptTokens(),
                entity.getCompletionTokens() == null ? 0 : entity.getCompletionTokens(),
                entity.getProcessingTimeMs() == null ? 0L : entity.getProcessingTimeMs(),
                entity.getCreateTime());
    }

    public static List<ChatMessage> toDomain(List<ChatMessageDO> entities) {
        if (entities == null || entities.isEmpty()) {
            return Collections.emptyList();
        }
        return entities.stream().map(ChatMessageConverter::toDomain).toList();
    }
}
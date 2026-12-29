package com.youyu.ai.infrastructure.persistence.converter;

import com.youyu.ai.domain.model.AiKnowledgeBase;
import com.youyu.ai.infrastructure.persistence.entity.AiKnowledgeBaseDO;

/**
 * AI 知识库 领域模型 ↔ 持久化对象 转换。
 */
public final class AiKnowledgeBaseConverter {

    private AiKnowledgeBaseConverter() {
    }

    public static AiKnowledgeBase toBase(AiKnowledgeBaseDO entity) {
        if (entity == null) {
            return null;
        }
        return AiKnowledgeBase.restore(entity.getId(), entity.getName(), entity.getDescription(),
                entity.getVisibility(), entity.getOwnerId(), entity.getCreateTime(), entity.getUpdateTime());
    }

    public static AiKnowledgeBaseDO toDO(AiKnowledgeBase base) {
        AiKnowledgeBaseDO entity = new AiKnowledgeBaseDO();
        entity.setId(base.getId());
        entity.setName(base.getName());
        entity.setDescription(base.getDescription());
        entity.setVisibility(base.getVisibility());
        entity.setOwnerId(base.getOwnerId());
        return entity;
    }
}

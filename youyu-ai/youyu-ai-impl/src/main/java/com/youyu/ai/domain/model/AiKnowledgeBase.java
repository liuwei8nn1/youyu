package com.youyu.ai.domain.model;

import lombok.Getter;

import java.time.LocalDateTime;

/**
 * AI 知识库（文档的逻辑分组），事实源 {@code yy_ai_knowledge_base}。
 * <p>
 * 可见性规则保持简单：PUBLIC 所有用户可检索；RESTRICTED 仅所有者与授权用户可检索。
 */
@Getter
public class AiKnowledgeBase {

    public static final String VISIBILITY_PUBLIC = "PUBLIC";
    public static final String VISIBILITY_RESTRICTED = "RESTRICTED";

    private Long id;
    private String name;
    private String description;
    private String visibility;
    private Long ownerId;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

    private AiKnowledgeBase() {
    }

    public static AiKnowledgeBase create(String name, String description, String visibility, Long ownerId) {
        AiKnowledgeBase base = new AiKnowledgeBase();
        base.name = name;
        base.description = description;
        base.visibility = visibility;
        base.ownerId = ownerId;
        return base;
    }

    public static AiKnowledgeBase restore(Long id, String name, String description, String visibility, Long ownerId,
                                          LocalDateTime createTime, LocalDateTime updateTime) {
        AiKnowledgeBase base = new AiKnowledgeBase();
        base.id = id;
        base.name = name;
        base.description = description;
        base.visibility = visibility;
        base.ownerId = ownerId;
        base.createTime = createTime;
        base.updateTime = updateTime;
        return base;
    }

    public boolean isPublic() {
        return VISIBILITY_PUBLIC.equals(visibility);
    }
}

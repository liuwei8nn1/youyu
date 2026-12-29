package com.youyu.ai.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.youyu.framework.datasource.mybatis.LogicDeleteBaseDO;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDateTime;

/**
 * AI 知识库持久化对象。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("yy_ai_knowledge_base")
public class AiKnowledgeBaseDO extends LogicDeleteBaseDO {

    @Serial
    private static final long serialVersionUID = 1L;

    private String name;
    private String description;
    private String visibility;
    private Long ownerId;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

    public static final String NAME = "name";
}

package com.youyu.ai.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.youyu.framework.datasource.mybatis.Bean;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 知识库切片持久化对象。
 * <p>
 * 不继承 BaseDO / LogicDeleteBaseDO：切片表没有 update_time / create_by / update_by，
 * 继承会触发自动填充写入不存在的列；也没有逻辑删除（删除资料时物理删切片）。
 * {@code search_vector} 是数据库生成列，不映射；仅写 {@code content_bigram}。
 */
@Data
@TableName("yy_ai_knowledge_chunk")
public class AiKnowledgeChunkDO implements Bean<Long>, Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long docId;
    private Integer chunkIndex;
    private String title;
    private String sectionPath;
    private String content;
    private String contentBigram;

    /** 向量字面量，仅作自定义 INSERT 参数，不对应实体列 */
    @TableField(exist = false)
    private String embeddingLiteral;
}
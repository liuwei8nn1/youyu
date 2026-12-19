package com.youyu.ai.domain.model;

import java.util.Locale;

/**
 * 知识库词项通道策略。
 * <p>
 * 生产检索由 {@code youyu.ai.knowledge.retrieve.lexical-strategy} 固定选择一种；
 * 检索调试台可临时指定用于对比两种词项效果。
 */
public enum KnowledgeLexicalStrategy {

    /** 应用层 CJK bigram + PostgreSQL ts_rank_cd */
    BIGRAM,

    /** ParadeDB pg_search BM25 + pdb.jieba 中文分词 */
    BM25;

    public static KnowledgeLexicalStrategy of(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return KnowledgeLexicalStrategy.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
package com.youyu.ai.domain.model;

import java.util.Locale;

/**
 * 知识库词项通道策略（两种策略都由数据库 pdb.jieba 分词，区别只在排序算法）。
 * <p>
 * 生产检索由 {@code youyu.ai.knowledge.retrieve.lexical-strategy} 固定选择一种；
 * 检索调试台可临时指定用于对比两种排序效果。
 */
public enum KnowledgeLexicalStrategy {

    /** PostgreSQL 原生全文检索 + ts_rank_cd（cover density），不使用 BM25 */
    TS_RANK,

    /** ParadeDB pg_search BM25（词频饱和、IDF、文档长度归一化） */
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
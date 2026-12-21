package com.youyu.ai.domain.model;

import com.youyu.common.util.StringUtil;

import java.util.List;

/**
 * LLM 生成的本轮知识库检索计划。
 *
 * @param intent         意图分类（决定回答规则口径）
 * @param needRetrieval  本轮是否需要检索知识库
 * @param rewrittenQuery 需要检索时的改写查询（向量通道使用），不检索时为空字符串
 * @param keywords       需要检索时的词项检索关键词（BM25 / TS_RANK 使用），不检索时为空列表
 */
public record KnowledgeRetrievalPlan(KnowledgeIntent intent, boolean needRetrieval, String rewrittenQuery,
                                     List<String> keywords) {

    /** 改写查询字符上限 */
    public static final int MAX_QUERY_CHARS = 500;

    public KnowledgeRetrievalPlan {
        intent = intent == null ? KnowledgeIntent.UNKNOWN : intent;
        rewrittenQuery = rewrittenQuery == null ? "" : rewrittenQuery;
        keywords = keywords == null ? List.of() : List.copyOf(keywords);
    }

    /**
     * 是否按政策口径回答。
     */
    public boolean policyScoped() {
        return intent.policyScoped();
    }

    /**
     * 规划模型调用失败时的保守降级：直接检索原始问题，关键词为空时由检索核心回退分词。
     */
    public static KnowledgeRetrievalPlan fallback(String question) {
        String query = question == null ? "" : question.trim();
        return new KnowledgeRetrievalPlan(KnowledgeIntent.UNKNOWN, true,
                StringUtil.truncate(query, MAX_QUERY_CHARS), List.of());
    }
}

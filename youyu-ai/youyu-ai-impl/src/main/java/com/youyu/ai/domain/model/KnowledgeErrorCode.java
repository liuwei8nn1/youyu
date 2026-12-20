package com.youyu.ai.domain.model;

/**
 * 知识库处理失败码与账本场景常量（阶段一）。
 * <p>
 * 失败码只存枚举值，前端文案由后端按 {@link #messageKey(String)} 走 i18n 渲染；
 * 账本场景不进 {@link AiScene} 枚举——那是有路由配置的业务对话场景，向量化是内部能力。
 */
public final class KnowledgeErrorCode {

    public static final String PARSE_FAILED = "PARSE_FAILED";
    public static final String EMPTY_TEXT = "EMPTY_TEXT";
    public static final String TOO_LONG = "TOO_LONG";
    public static final String EMBED_FAILED = "EMBED_FAILED";
    public static final String EMBED_NOT_CONFIGURED = "EMBED_NOT_CONFIGURED";
    public static final String CANCELLED = "CANCELLED";
    public static final String INTERNAL_ERROR = "INTERNAL_ERROR";

    /** 账本 scene_code：资料切片 embedding */
    public static final String SCENE_INGEST = "KNOWLEDGE_INGEST";
    /** 账本 scene_code：用户提问 query embedding */
    public static final String SCENE_QUERY = "KNOWLEDGE_QUERY";
    /** 账本 call_type：向量化 */
    public static final String CALL_TYPE_EMBEDDING = "embedding";

    private KnowledgeErrorCode() {
    }

    /**
     * 失败码 → i18n key；未知值回落 INTERNAL_ERROR 文案。
     */
    public static String messageKey(String errorCode) {
        if (errorCode == null) {
            return null;
        }
        return switch (errorCode) {
            case PARSE_FAILED -> com.youyu.ai.api.constant.AiI18nKey.AI_KNOWLEDGE_ERROR_PARSE_FAILED;
            case EMPTY_TEXT -> com.youyu.ai.api.constant.AiI18nKey.AI_KNOWLEDGE_ERROR_EMPTY_TEXT;
            case TOO_LONG -> com.youyu.ai.api.constant.AiI18nKey.AI_KNOWLEDGE_ERROR_TOO_LONG;
            case EMBED_FAILED -> com.youyu.ai.api.constant.AiI18nKey.AI_KNOWLEDGE_ERROR_EMBED_FAILED;
            case EMBED_NOT_CONFIGURED -> com.youyu.ai.api.constant.AiI18nKey.AI_KNOWLEDGE_ERROR_EMBED_NOT_CONFIGURED;
            case CANCELLED -> com.youyu.ai.api.constant.AiI18nKey.AI_KNOWLEDGE_ERROR_CANCELLED;
            default -> com.youyu.ai.api.constant.AiI18nKey.AI_KNOWLEDGE_ERROR_INTERNAL;
        };
    }
}
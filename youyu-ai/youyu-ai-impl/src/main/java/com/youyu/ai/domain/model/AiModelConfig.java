package com.youyu.ai.domain.model;

import lombok.Getter;

/**
 * AI 模型配置（领域模型）：一个提供商下的具体模型及其上下文/摘要策略（CHAT）或向量参数（EMBEDDING）。
 * <p>
 * 不同模型上下文长度不同，因此摘要压缩、请求窗口等参数按模型维护，而不是全局配置文件。
 * 事实源是 {@code yy_ai_model_config}；{@code providerCode + modelCode} 唯一。
 * <p>
 * {@code modelType} 区分 {@code CHAT}（聊天 / 摘要等会话模型）与 {@code EMBEDDING}（知识库向量模型）；
 * 聊天链路（{@link com.youyu.ai.domain.service.ModelCatalog} 的 CHAT 查询）看不到 EMBEDDING 行。
 */
@Getter
public class AiModelConfig {

    /** 模型类型：聊天 / 摘要模型 */
    public static final String TYPE_CHAT = "CHAT";
    /** 模型类型：向量模型（知识库检索） */
    public static final String TYPE_EMBEDDING = "EMBEDDING";
    /** 向量维度锁死 1024（与 yy_ai_knowledge_chunk.embedding vector(1024) 一致） */
    public static final int EMBEDDING_DIMENSION = 1024;

    public static final int DEFAULT_CONTEXT_WINDOW_TOKENS = 32_000;
    public static final int DEFAULT_CONTEXT_MESSAGES = 20;
    public static final int DEFAULT_SUMMARY_TRIGGER_TOKENS = 1000;
    public static final int DEFAULT_SUMMARY_KEEP_MESSAGES = 6;
    public static final int DEFAULT_SUMMARY_CHARS_PER_TOKEN = 2;

    private Long id;
    private String modelType;
    private String providerCode;
    private String modelCode;
    private String displayName;
    private boolean enabled;
    private int contextWindowTokens;
    private int contextMessages;
    private boolean summaryEnabled;
    private int summaryTriggerTokens;
    private int summaryKeepMessages;
    private int summaryCharsPerToken;
    private Integer embeddingDimension;
    private int embeddingPricePer1k;
    private String remark;
    private long configVersion;

    private AiModelConfig() {
    }

    public static AiModelConfig create(String modelType, String providerCode, String modelCode, String displayName,
                                       boolean enabled, int contextWindowTokens, int contextMessages,
                                       boolean summaryEnabled, int summaryTriggerTokens,
                                       int summaryKeepMessages, int summaryCharsPerToken,
                                       Integer embeddingDimension, int embeddingPricePer1k, String remark) {
        AiModelConfig config = new AiModelConfig();
        config.modelType = normalizeType(modelType);
        config.providerCode = providerCode;
        config.modelCode = modelCode;
        config.displayName = displayName;
        config.enabled = enabled;
        config.contextWindowTokens = contextWindowTokens;
        config.contextMessages = contextMessages;
        config.summaryEnabled = summaryEnabled;
        config.summaryTriggerTokens = summaryTriggerTokens;
        config.summaryKeepMessages = summaryKeepMessages;
        config.summaryCharsPerToken = summaryCharsPerToken;
        config.embeddingDimension = embeddingDimension;
        config.embeddingPricePer1k = embeddingPricePer1k;
        config.remark = remark;
        config.configVersion = 1L;
        return config;
    }

    public static AiModelConfig restore(String modelType, String providerCode, String modelCode, String displayName,
                                        boolean enabled, int contextWindowTokens, int contextMessages,
                                        boolean summaryEnabled, int summaryTriggerTokens,
                                        int summaryKeepMessages, int summaryCharsPerToken,
                                        Integer embeddingDimension, int embeddingPricePer1k, String remark,
                                        long configVersion) {
        AiModelConfig config = new AiModelConfig();
        config.modelType = normalizeType(modelType);
        config.providerCode = providerCode;
        config.modelCode = modelCode;
        config.displayName = displayName;
        config.enabled = enabled;
        config.contextWindowTokens = contextWindowTokens;
        config.contextMessages = contextMessages;
        config.summaryEnabled = summaryEnabled;
        config.summaryTriggerTokens = summaryTriggerTokens;
        config.summaryKeepMessages = summaryKeepMessages;
        config.summaryCharsPerToken = summaryCharsPerToken;
        config.embeddingDimension = embeddingDimension;
        config.embeddingPricePer1k = embeddingPricePer1k;
        config.remark = remark;
        config.configVersion = configVersion;
        return config;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public boolean isEmbedding() {
        return TYPE_EMBEDDING.equals(modelType);
    }

    /** 向量模型标识（写入资料表 embedding_model 的值）：provider_code:model_code */
    public String embeddingModelKey() {
        return providerCode + ":" + modelCode;
    }

    /**
     * 管理端编辑：provider/model/类型标识不可改（要换模型请新建配置），其余字段可改并递增版本。
     */
    public void updateInfo(String displayName, boolean enabled, int contextWindowTokens,
                           int contextMessages, boolean summaryEnabled, int summaryTriggerTokens,
                           int summaryKeepMessages, int summaryCharsPerToken,
                           Integer embeddingDimension, int embeddingPricePer1k, String remark) {
        this.displayName = displayName;
        this.enabled = enabled;
        this.contextWindowTokens = contextWindowTokens;
        this.contextMessages = contextMessages;
        this.summaryEnabled = summaryEnabled;
        this.summaryTriggerTokens = summaryTriggerTokens;
        this.summaryKeepMessages = summaryKeepMessages;
        this.summaryCharsPerToken = summaryCharsPerToken;
        this.embeddingDimension = embeddingDimension;
        this.embeddingPricePer1k = embeddingPricePer1k;
        this.remark = remark;
        this.configVersion++;
    }

    /** 空类型按 CHAT 处理（与列默认值一致）；非法类型由入口校验先拦截 */
    public static String normalizeType(String modelType) {
        return modelType == null || modelType.isBlank() ? TYPE_CHAT : modelType.trim().toUpperCase(java.util.Locale.ROOT);
    }
}
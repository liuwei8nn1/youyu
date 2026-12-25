package com.youyu.ai.domain.model;

import lombok.Getter;

/**
 * AI 模型配置（领域模型）：一个提供商下的具体模型及其上下文/摘要策略（CHAT）或向量参数（EMBEDDING）。
 * <p>
 * 不同模型上下文长度不同，因此摘要压缩、请求窗口等参数按模型维护，而不是全局配置文件。
 * 事实源是 {@code yy_ai_model_config}；{@code providerId + modelCode} 唯一。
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
    public static final int DEFAULT_MAX_MODEL_CALLS_PER_RUN = 10;
    public static final int DEFAULT_SUMMARY_TRIGGER_TOKENS = 1000;
    public static final int DEFAULT_SUMMARY_KEEP_MESSAGES = 6;
    public static final int DEFAULT_SUMMARY_CHARS_PER_TOKEN = 2;
    /** 默认自动路由权重 */
    public static final int DEFAULT_WEIGHT = 100;
    /** 空厂商参数 */
    public static final String DEFAULT_VENDOR_PARAMS = "{}";

    /** 主键 ID */
    private Long id;
    /** 模型类型：CHAT / EMBEDDING */
    private String modelType;
    /** 所属提供商主键，对应 yy_ai_provider_config.id */
    private Long providerId;
    /**
     * 所属提供商编码：不落库，由仓储加载时按 providerId 回填，仅用于展示与向量模型标识。
     */
    private String providerCode;
    /** API 实际模型编码（如 qwen-plus / deepseek-chat） */
    private String modelCode;
    /** 展示名，H5 模型选择器显示 */
    private String displayName;
    /** 是否启用：停用后 H5 不可选、也不能被指定调用 */
    private boolean enabled;
    /** 展示排序，升序，0 表示未设置 */
    private int sortOrder;
    /** 自动路由权重 0-100，0 表示不参与自动路由（当前仅存储） */
    private int weight;
    /** 模型级厂商参数 JSON，覆盖厂商级同名配置 */
    private String vendorParams;
    /** 模型上下文窗口（token） */
    private int contextWindowTokens;
    /** 每次模型请求保留的历史消息条数兜底上限（0 表示不限） */
    private int contextMessages;
    /** 单次用户提问内最多模型迭代次数（工具循环每多一轮工具多一次模型调用） */
    private int maxModelCallsPerRun;
    /** 是否启用状态级摘要压缩 */
    private boolean summaryEnabled;
    /** 摘要触发阈值（估算 token） */
    private int summaryTriggerTokens;
    /** 摘要时保留的最近消息条数（按整轮对齐） */
    private int summaryKeepMessages;
    /** 估算 token 的字符/token 比值 */
    private int summaryCharsPerToken;
    /** 向量维度（仅 EMBEDDING，固定 1024） */
    private Integer embeddingDimension;
    /** 向量单价（分/千 token，仅 EMBEDDING） */
    private int embeddingPricePer1k;
    /** 备注 */
    private String remark;
    /** 配置版本，变更自增，驱动 Agent 缓存失效 */
    private long configVersion;

    private AiModelConfig() {
    }

    public static AiModelConfig create(String modelType, Long providerId, String modelCode, String displayName,
                                       boolean enabled, int contextWindowTokens, int contextMessages,
                                       boolean summaryEnabled, int summaryTriggerTokens,
                                       int summaryKeepMessages, int summaryCharsPerToken,
                                       Integer embeddingDimension, int embeddingPricePer1k, String remark) {
        return create(modelType, providerId, modelCode, displayName, enabled, contextWindowTokens, contextMessages,
                DEFAULT_MAX_MODEL_CALLS_PER_RUN, summaryEnabled, summaryTriggerTokens,
                summaryKeepMessages, summaryCharsPerToken, embeddingDimension, embeddingPricePer1k, remark,
                0, DEFAULT_WEIGHT, DEFAULT_VENDOR_PARAMS);
    }

    public static AiModelConfig create(String modelType, Long providerId, String modelCode, String displayName,
                                       boolean enabled, int contextWindowTokens, int contextMessages,
                                       int maxModelCallsPerRun,
                                       boolean summaryEnabled, int summaryTriggerTokens,
                                       int summaryKeepMessages, int summaryCharsPerToken,
                                       Integer embeddingDimension, int embeddingPricePer1k, String remark) {
        return create(modelType, providerId, modelCode, displayName, enabled, contextWindowTokens, contextMessages,
                maxModelCallsPerRun, summaryEnabled, summaryTriggerTokens, summaryKeepMessages,
                summaryCharsPerToken, embeddingDimension, embeddingPricePer1k, remark,
                0, DEFAULT_WEIGHT, DEFAULT_VENDOR_PARAMS);
    }

    /**
     * 新建模型配置（完整版）：版本从 1 开始。
     */
    public static AiModelConfig create(String modelType, Long providerId, String modelCode, String displayName,
                                       boolean enabled, int contextWindowTokens, int contextMessages,
                                       int maxModelCallsPerRun, boolean summaryEnabled, int summaryTriggerTokens,
                                       int summaryKeepMessages, int summaryCharsPerToken,
                                       Integer embeddingDimension, int embeddingPricePer1k, String remark,
                                       int sortOrder, int weight, String vendorParams) {
        AiModelConfig config = new AiModelConfig();
        config.modelType = normalizeType(modelType);
        config.providerId = providerId;
        config.modelCode = modelCode;
        config.displayName = displayName;
        config.enabled = enabled;
        config.sortOrder = sortOrder;
        config.weight = weight;
        config.vendorParams = normalizeVendorParams(vendorParams);
        config.contextWindowTokens = contextWindowTokens;
        config.contextMessages = contextMessages;
        config.maxModelCallsPerRun = maxModelCallsPerRun;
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

    public static AiModelConfig restore(String modelType, Long providerId, String modelCode, String displayName,
                                        boolean enabled, int contextWindowTokens, int contextMessages,
                                        boolean summaryEnabled, int summaryTriggerTokens,
                                        int summaryKeepMessages, int summaryCharsPerToken,
                                        Integer embeddingDimension, int embeddingPricePer1k, String remark,
                                        long configVersion) {
        return restore(modelType, providerId, modelCode, displayName, enabled, contextWindowTokens, contextMessages,
                DEFAULT_MAX_MODEL_CALLS_PER_RUN, summaryEnabled, summaryTriggerTokens, summaryKeepMessages,
                summaryCharsPerToken, embeddingDimension, embeddingPricePer1k, remark, configVersion,
                0, DEFAULT_WEIGHT, DEFAULT_VENDOR_PARAMS);
    }

    public static AiModelConfig restore(String modelType, Long providerId, String modelCode, String displayName,
                                        boolean enabled, int contextWindowTokens, int contextMessages,
                                        int maxModelCallsPerRun,
                                        boolean summaryEnabled, int summaryTriggerTokens,
                                        int summaryKeepMessages, int summaryCharsPerToken,
                                        Integer embeddingDimension, int embeddingPricePer1k, String remark,
                                        long configVersion) {
        return restore(modelType, providerId, modelCode, displayName, enabled, contextWindowTokens, contextMessages,
                maxModelCallsPerRun, summaryEnabled, summaryTriggerTokens, summaryKeepMessages,
                summaryCharsPerToken, embeddingDimension, embeddingPricePer1k, remark, configVersion,
                0, DEFAULT_WEIGHT, DEFAULT_VENDOR_PARAMS);
    }

    /**
     * 还原模型配置（完整版，持久化层使用）。
     */
    public static AiModelConfig restore(String modelType, Long providerId, String modelCode, String displayName,
                                        boolean enabled, int contextWindowTokens, int contextMessages,
                                        int maxModelCallsPerRun, boolean summaryEnabled, int summaryTriggerTokens,
                                        int summaryKeepMessages, int summaryCharsPerToken,
                                        Integer embeddingDimension, int embeddingPricePer1k, String remark,
                                        long configVersion, int sortOrder, int weight, String vendorParams) {
        AiModelConfig config = new AiModelConfig();
        config.modelType = normalizeType(modelType);
        config.providerId = providerId;
        config.modelCode = modelCode;
        config.displayName = displayName;
        config.enabled = enabled;
        config.sortOrder = sortOrder;
        config.weight = weight;
        config.vendorParams = normalizeVendorParams(vendorParams);
        config.contextWindowTokens = contextWindowTokens;
        config.contextMessages = contextMessages;
        config.maxModelCallsPerRun = maxModelCallsPerRun;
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

    /** 回填展示用的提供商编码（仓储加载时设置，不落库） */
    public void attachProviderCode(String providerCode) {
        this.providerCode = providerCode;
    }

    public boolean isEmbedding() {
        return TYPE_EMBEDDING.equals(modelType);
    }

    /**
     * 向量模型标识（写入资料表 embedding_model 的值）：{@code provider_code:model_code}。
     * <p>
     * 编码未回填时退化为 {@code p<providerId>:modelCode}，仅用于极端兜底，正常链路都会走仓储回填。
     */
    public String embeddingModelKey() {
        String code = providerCode != null && !providerCode.isBlank()
                ? providerCode : "p" + providerId;
        return code + ":" + modelCode;
    }

    /**
     * 管理端编辑：provider/model/类型标识不可改（要换模型请新建配置），其余字段可改并递增版本。
     */
    public void updateInfo(String displayName, boolean enabled, int contextWindowTokens,
                           int contextMessages, int maxModelCallsPerRun,
                           boolean summaryEnabled, int summaryTriggerTokens,
                           int summaryKeepMessages, int summaryCharsPerToken,
                           Integer embeddingDimension, int embeddingPricePer1k, String remark) {
        updateInfo(displayName, enabled, contextWindowTokens, contextMessages, maxModelCallsPerRun,
                summaryEnabled, summaryTriggerTokens, summaryKeepMessages, summaryCharsPerToken,
                embeddingDimension, embeddingPricePer1k, remark, this.sortOrder, this.weight, this.vendorParams);
    }

    /**
     * 管理端编辑（完整版）：额外支持排序、权重、厂商参数。
     */
    public void updateInfo(String displayName, boolean enabled, int contextWindowTokens,
                           int contextMessages, int maxModelCallsPerRun,
                           boolean summaryEnabled, int summaryTriggerTokens,
                           int summaryKeepMessages, int summaryCharsPerToken,
                           Integer embeddingDimension, int embeddingPricePer1k, String remark,
                           int sortOrder, int weight, String vendorParams) {
        this.displayName = displayName;
        this.enabled = enabled;
        this.contextWindowTokens = contextWindowTokens;
        this.contextMessages = contextMessages;
        this.maxModelCallsPerRun = maxModelCallsPerRun;
        this.summaryEnabled = summaryEnabled;
        this.summaryTriggerTokens = summaryTriggerTokens;
        this.summaryKeepMessages = summaryKeepMessages;
        this.summaryCharsPerToken = summaryCharsPerToken;
        this.embeddingDimension = embeddingDimension;
        this.embeddingPricePer1k = embeddingPricePer1k;
        this.remark = remark;
        this.sortOrder = sortOrder;
        this.weight = weight;
        this.vendorParams = normalizeVendorParams(vendorParams);
        this.configVersion++;
    }

    /** 空类型按 CHAT 处理（与列默认值一致）；非法类型由入口校验先拦截 */
    public static String normalizeType(String modelType) {
        return modelType == null || modelType.isBlank() ? TYPE_CHAT : modelType.trim().toUpperCase(java.util.Locale.ROOT);
    }

    /** 厂商参数空值统一落成空对象 */
    public static String normalizeVendorParams(String vendorParams) {
        return vendorParams == null || vendorParams.isBlank() ? DEFAULT_VENDOR_PARAMS : vendorParams.trim();
    }
}

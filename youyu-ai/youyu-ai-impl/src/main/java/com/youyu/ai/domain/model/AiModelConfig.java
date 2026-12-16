package com.youyu.ai.domain.model;

import lombok.Getter;

/**
 * AI 模型配置（领域模型）：一个提供商下的具体模型及其上下文/摘要策略。
 * <p>
 * 不同模型上下文长度不同，因此摘要压缩、请求窗口等参数按模型维护，而不是全局配置文件。
 * 事实源是 {@code yy_ai_model_config}；{@code providerCode + modelCode} 唯一。
 */
@Getter
public class AiModelConfig {

    public static final int DEFAULT_CONTEXT_WINDOW_TOKENS = 32_000;
    public static final int DEFAULT_CONTEXT_MESSAGES = 20;
    public static final int DEFAULT_SUMMARY_TRIGGER_TOKENS = 1000;
    public static final int DEFAULT_SUMMARY_KEEP_MESSAGES = 6;
    public static final int DEFAULT_SUMMARY_CHARS_PER_TOKEN = 2;

    private Long id;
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
    private String remark;
    private long configVersion;

    private AiModelConfig() {
    }

    public static AiModelConfig create(String providerCode, String modelCode, String displayName,
                                       boolean enabled, int contextWindowTokens, int contextMessages,
                                       boolean summaryEnabled, int summaryTriggerTokens,
                                       int summaryKeepMessages, int summaryCharsPerToken, String remark) {
        AiModelConfig config = new AiModelConfig();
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
        config.remark = remark;
        config.configVersion = 1L;
        return config;
    }

    public static AiModelConfig restore(String providerCode, String modelCode, String displayName,
                                        boolean enabled, int contextWindowTokens, int contextMessages,
                                        boolean summaryEnabled, int summaryTriggerTokens,
                                        int summaryKeepMessages, int summaryCharsPerToken, String remark,
                                        long configVersion) {
        AiModelConfig config = new AiModelConfig();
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
        config.remark = remark;
        config.configVersion = configVersion;
        return config;
    }

    public void setId(Long id) {
        this.id = id;
    }

    /**
     * 管理端编辑：provider/model 标识不可改（要换模型请新建配置），其余字段可改并递增版本。
     */
    public void updateInfo(String displayName, boolean enabled, int contextWindowTokens,
                           int contextMessages, boolean summaryEnabled, int summaryTriggerTokens,
                           int summaryKeepMessages, int summaryCharsPerToken, String remark) {
        this.displayName = displayName;
        this.enabled = enabled;
        this.contextWindowTokens = contextWindowTokens;
        this.contextMessages = contextMessages;
        this.summaryEnabled = summaryEnabled;
        this.summaryTriggerTokens = summaryTriggerTokens;
        this.summaryKeepMessages = summaryKeepMessages;
        this.summaryCharsPerToken = summaryCharsPerToken;
        this.remark = remark;
        this.configVersion++;
    }
}
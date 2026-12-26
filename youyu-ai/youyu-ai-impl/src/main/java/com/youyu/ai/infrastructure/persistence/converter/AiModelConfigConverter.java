package com.youyu.ai.infrastructure.persistence.converter;

import com.youyu.ai.domain.model.AiModelConfig;
import com.youyu.ai.infrastructure.persistence.entity.AiModelConfigDO;

/**
 * AI 模型配置 DO ↔ 领域模型转换。
 */
public final class AiModelConfigConverter {

    private AiModelConfigConverter() {
    }

    public static AiModelConfig toModel(AiModelConfigDO configDO) {
        if (configDO == null) {
            return null;
        }
        AiModelConfig config = AiModelConfig.restore(
                configDO.getModelType(),
                configDO.getProviderId(),
                configDO.getModelCode(),
                configDO.getDisplayName(),
                isTrue(configDO.getEnabled()),
                intOrDefault(configDO.getContextWindowTokens(), AiModelConfig.DEFAULT_CONTEXT_WINDOW_TOKENS),
                intOrDefault(configDO.getContextMessages(), AiModelConfig.DEFAULT_CONTEXT_MESSAGES),
                intOrDefault(configDO.getMaxModelCallsPerRun(), AiModelConfig.DEFAULT_MAX_MODEL_CALLS_PER_RUN),
                configDO.getSummaryEnabled() == null || configDO.getSummaryEnabled() == 1,
                intOrDefault(configDO.getSummaryTriggerTokens(), AiModelConfig.DEFAULT_SUMMARY_TRIGGER_TOKENS),
                intOrDefault(configDO.getSummaryKeepMessages(), AiModelConfig.DEFAULT_SUMMARY_KEEP_MESSAGES),
                intOrDefault(configDO.getSummaryCharsPerToken(), AiModelConfig.DEFAULT_SUMMARY_CHARS_PER_TOKEN),
                configDO.getEmbeddingDimension(),
                intOrDefault(configDO.getInputPricePer1k(), 0),
                intOrDefault(configDO.getOutputPricePer1k(), 0),
                configDO.getRemark(),
                configDO.getConfigVersion() == null ? 0L : configDO.getConfigVersion(),
                intOrDefault(configDO.getSortOrder(), 0),
                intOrDefault(configDO.getWeight(), AiModelConfig.DEFAULT_WEIGHT),
                configDO.getVendorParams());
        config.setId(configDO.getId());
        return config;
    }

    public static AiModelConfigDO toDO(AiModelConfig config) {
        if (config == null) {
            return null;
        }
        AiModelConfigDO configDO = new AiModelConfigDO();
        configDO.setId(config.getId());
        configDO.setModelType(config.getModelType());
        configDO.setProviderId(config.getProviderId());
        configDO.setModelCode(config.getModelCode());
        configDO.setDisplayName(config.getDisplayName());
        configDO.setEnabled(config.isEnabled() ? 1 : 0);
        configDO.setSortOrder(config.getSortOrder());
        configDO.setWeight(config.getWeight());
        configDO.setInputPricePer1k(config.getInputPricePer1k());
        configDO.setOutputPricePer1k(config.getOutputPricePer1k());
        configDO.setVendorParams(config.getVendorParams());
        configDO.setContextWindowTokens(config.getContextWindowTokens());
        configDO.setContextMessages(config.getContextMessages());
        configDO.setMaxModelCallsPerRun(config.getMaxModelCallsPerRun());
        configDO.setSummaryEnabled(config.isSummaryEnabled() ? 1 : 0);
        configDO.setSummaryTriggerTokens(config.getSummaryTriggerTokens());
        configDO.setSummaryKeepMessages(config.getSummaryKeepMessages());
        configDO.setSummaryCharsPerToken(config.getSummaryCharsPerToken());
        configDO.setEmbeddingDimension(config.getEmbeddingDimension());
        configDO.setConfigVersion(config.getConfigVersion());
        configDO.setRemark(config.getRemark());
        return configDO;
    }

    private static boolean isTrue(Integer flag) {
        return flag != null && flag == 1;
    }

    private static int intOrDefault(Integer value, int defaultValue) {
        return value == null ? defaultValue : value;
    }
}
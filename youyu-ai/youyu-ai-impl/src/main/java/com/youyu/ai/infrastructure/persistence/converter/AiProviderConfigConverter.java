package com.youyu.ai.infrastructure.persistence.converter;

import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.infrastructure.persistence.entity.AiProviderConfigDO;

/**
 * AI 提供商配置 DO ↔ 领域模型转换（仅 persistence 层使用）。
 * <p>
 * 手写而不是 MapStruct 自动映射：DO 用 0/1 标记列和可空数值，领域模型做了默认值归并；
 * api_key 是影子字段（{@code apiKey} 不落库，由框架加解密到 {@code apiKeyCipher}）。
 */
public final class AiProviderConfigConverter {

    private static final int DEFAULT_TIMEOUT_MS = 30_000;
    private static final int DEFAULT_MAX_RETRIES = 2;

    private AiProviderConfigConverter() {
    }

    public static AiProviderConfig toModel(AiProviderConfigDO configDO) {
        if (configDO == null) {
            return null;
        }
        AiProviderConfig config = AiProviderConfig.create(
                configDO.getProviderCode(),
                configDO.getDisplayName(),
                configDO.getBaseUrl(),
                configDO.getModel(),
                configDO.getApiKey(),
                isTrue(configDO.getEnabled()),
                isTrue(configDO.getIsDefault()),
                intOrDefault(configDO.getTimeoutMs(), DEFAULT_TIMEOUT_MS),
                intOrDefault(configDO.getMaxRetries(), DEFAULT_MAX_RETRIES),
                intOrDefault(configDO.getInputPricePer1k(), 0),
                intOrDefault(configDO.getOutputPricePer1k(), 0),
                null,
                configDO.getConfigVersion() == null ? 0L : configDO.getConfigVersion(),
                configDO.getVendor(),
                intOrDefault(configDO.getSortOrder(), 0),
                intOrDefault(configDO.getWeight(), AiProviderConfig.DEFAULT_WEIGHT),
                configDO.getVendorParams());
        config.setId(configDO.getId());
        config.restoreState(configDO.getHealthStatus(), configDO.getLastCheckTime(), configDO.getRemark());
        return config;
    }

    public static AiProviderConfigDO toDO(AiProviderConfig config) {
        if (config == null) {
            return null;
        }
        AiProviderConfigDO configDO = new AiProviderConfigDO();
        configDO.setId(config.getId());
        configDO.setProviderCode(config.getProviderCode());
        configDO.setDisplayName(config.getDisplayName());
        configDO.setBaseUrl(config.getBaseUrl());
        configDO.setModel(config.getModel());
        configDO.setVendor(config.getVendor());
        configDO.setVendorParams(config.getVendorParams());
        configDO.setSortOrder(config.getSortOrder());
        configDO.setWeight(config.getWeight());
        configDO.setApiKey(config.getApiKey());
        configDO.setEnabled(config.isEnabled() ? 1 : 0);
        configDO.setIsDefault(config.isDefaultProvider() ? 1 : 0);
        configDO.setTimeoutMs(config.getTimeoutMs());
        configDO.setMaxRetries(config.getMaxRetries());
        configDO.setInputPricePer1k(config.getInputPricePer1k());
        configDO.setOutputPricePer1k(config.getOutputPricePer1k());
        configDO.setHealthStatus(config.getHealthStatus());
        configDO.setLastCheckTime(config.getLastCheckTime());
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

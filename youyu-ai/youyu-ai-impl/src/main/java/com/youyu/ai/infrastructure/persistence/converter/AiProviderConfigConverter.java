package com.youyu.ai.infrastructure.persistence.converter;

import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.infrastructure.persistence.entity.AiProviderConfigDO;

/**
 * AI 提供商配置 DO ↔ 领域模型转换（仅 persistence 层使用）。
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
        AiProviderConfig config = AiProviderConfig.restore(
                configDO.getProviderCode(),
                configDO.getDisplayName(),
                configDO.getBaseUrl(),
                configDO.getApiKey(),
                isTrue(configDO.getEnabled()),
                intOrDefault(configDO.getTimeoutMs(), DEFAULT_TIMEOUT_MS),
                intOrDefault(configDO.getMaxRetries(), DEFAULT_MAX_RETRIES),
                configDO.getVendor(),
                intOrDefault(configDO.getSortOrder(), 0),
                configDO.getVendorParams(),
                configDO.getConfigVersion() == null ? 0L : configDO.getConfigVersion());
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
        configDO.setVendor(config.getVendor());
        configDO.setVendorParams(config.getVendorParams());
        configDO.setSortOrder(config.getSortOrder());
        configDO.setApiKey(config.getApiKey());
        configDO.setEnabled(config.isEnabled() ? 1 : 0);
        configDO.setTimeoutMs(config.getTimeoutMs());
        configDO.setMaxRetries(config.getMaxRetries());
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
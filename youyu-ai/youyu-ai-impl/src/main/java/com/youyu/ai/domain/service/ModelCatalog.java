package com.youyu.ai.domain.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.youyu.ai.constant.AiCacheSync;
import com.youyu.ai.domain.model.AiModelConfig;
import com.youyu.ai.domain.repository.AiModelConfigRepository;
import com.youyu.framework.cache.sync.core.CacheCleanHandler;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * AI 模型目录（领域服务）：加载启用的模型配置，按 id 或 provider+model 解析。
 * <p>
 * 与 {@link ProviderCatalog} 同一套路：本地 Caffeine 懒加载 + 10 分钟兜底过期，
 * 管理端写后广播 {@code ai:config} 或本机 refresh 立即失效。
 */
@Slf4j
@Service
public class ModelCatalog implements CacheCleanHandler {

    private static final String CACHE_KEY = "models";

    private final Cache<String, Snapshot> cache = Caffeine.newBuilder()
            .expireAfterWrite(10, TimeUnit.MINUTES)
            .maximumSize(1)
            .build();

    @Resource
    private AiModelConfigRepository repository;

    /** 按主键取启用模型；不存在或已停用返回 empty */
    public Optional<AiModelConfig> findEnabled(Long id) {
        if (id == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(snapshot().byId().get(id));
    }

    /**
     * 按 provider + model 取启用模型（兜底场景路由未传 modelId 时匹配模型级策略）。
     */
    public Optional<AiModelConfig> findEnabledByProviderAndModel(String providerCode, String modelCode) {
        if (providerCode == null || modelCode == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(snapshot().byProviderModel().get(providerModelKey(providerCode, modelCode)));
    }

    /**
     * 全部启用模型，按提供商、模型编码排序。
     */
    public List<AiModelConfig> listEnabled() {
        List<AiModelConfig> list = new ArrayList<>(snapshot().byId().values());
        list.sort(Comparator.comparing(AiModelConfig::getProviderCode).thenComparing(AiModelConfig::getModelCode));
        return list;
    }

    /** 失效本地快照：只清 Caffeine，不查库；下次访问才回源 DB。 */
    public void refresh() {
        cache.invalidateAll();
    }

    private Snapshot snapshot() {
        return cache.get(CACHE_KEY, key -> load());
    }

    private Snapshot load() {
        List<AiModelConfig> enabled = repository.findEnabledModels();
        Map<Long, AiModelConfig> byId = new LinkedHashMap<>();
        Map<String, AiModelConfig> byProviderModel = new LinkedHashMap<>();
        for (AiModelConfig config : enabled) {
            byId.put(config.getId(), config);
            byProviderModel.put(providerModelKey(config.getProviderCode(), config.getModelCode()), config);
        }
        log.info("AI 模型目录已加载，启用数量: {}", byId.size());
        return new Snapshot(Map.copyOf(byId), Map.copyOf(byProviderModel));
    }

    private static String providerModelKey(String providerCode, String modelCode) {
        return providerCode + "\u0000" + modelCode;
    }

    @Override
    public String supportType() {
        return AiCacheSync.TYPE;
    }

    @Override
    public String supportSubType() {
        return AiCacheSync.SUB_TYPE;
    }

    @Override
    public void cacheSync(String type, String subType, String cacheKey, Map<String, String> metadata) {
        log.info("收到缓存同步消息 [{}:{}]，失效 AI 模型快照，cacheKey: {}", type, subType, cacheKey);
        refresh();
    }

    private record Snapshot(Map<Long, AiModelConfig> byId, Map<String, AiModelConfig> byProviderModel) {
    }
}
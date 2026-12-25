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
 * AI 模型目录（领域服务）：加载启用的模型配置，按 id 或 providerId+model 解析。
 * <p>
 * 与 {@link ProviderCatalog} 同一套路：本地 Caffeine 懒加载 + 10 分钟兜底过期，
 * 管理端写后广播 {@code ai:config} 或本机 refresh 立即失效。
 * <p>
 * <b>按类型隔离</b>：聊天链路（{@code findEnabledChat*} / {@code listEnabledChat}）只认 {@code CHAT} 模型，
 * EMBEDDING 模型不会出现在 H5 模型选择器里，也不能被 {@code modelId} 传进会话；
 * 知识库只通过 {@link #findEnabledEmbedding()} 取唯一的启用向量模型（异常多行时取最早一条并记 warn）。
 * <p>
 * 排序口径：{@code sort_order} 升序 → {@code weight} 降序 → 提供商编码 → 模型编码，
 * 供 H5 模型选择器与后续自动路由候选集共用。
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

    /** 按主键取启用的 CHAT 模型；不存在 / 已停用 / 非 CHAT 返回 empty */
    public Optional<AiModelConfig> findEnabledChat(Long id) {
        if (id == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(snapshot().chatById().get(id));
    }

    /**
     * 按 providerId + model 取启用的 CHAT 模型（兜底场景路由未传 modelId 时匹配模型级策略）。
     */
    public Optional<AiModelConfig> findEnabledChatByProviderIdAndModel(Long providerId, String modelCode) {
        if (providerId == null || modelCode == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(snapshot().chatByProviderModel().get(providerModelKey(providerId, modelCode)));
    }

    /**
     * 全部启用的 CHAT 模型，按排序、权重、提供商编码、模型编码排序。
     */
    public List<AiModelConfig> listEnabledChat() {
        List<AiModelConfig> list = new ArrayList<>(snapshot().chatById().values());
        list.sort(Comparator.comparingInt(AiModelConfig::getSortOrder)
                .thenComparing(Comparator.comparingInt(AiModelConfig::getWeight).reversed())
                .thenComparing(AiModelConfig::getProviderCode, Comparator.nullsLast(String::compareTo))
                .thenComparing(AiModelConfig::getModelCode));
        return list;
    }

    /**
     * 当前启用的 EMBEDDING 模型（全局最多一条；读取 LIMIT 1 口径：按 id 取最早一条）。
     */
    public Optional<AiModelConfig> findEnabledEmbedding() {
        return Optional.ofNullable(snapshot().embedding());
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
        Map<Long, AiModelConfig> chatById = new LinkedHashMap<>();
        Map<String, AiModelConfig> chatByProviderModel = new LinkedHashMap<>();
        AiModelConfig embedding = null;
        for (AiModelConfig config : enabled) {
            if (config.isEmbedding()) {
                if (embedding == null || config.getId() < embedding.getId()) {
                    embedding = config;
                }
                continue;
            }
            chatById.put(config.getId(), config);
            chatByProviderModel.put(providerModelKey(config.getProviderId(), config.getModelCode()), config);
        }
        log.info("AI 模型目录已加载，启用 CHAT 数量: {}，EMBEDDING: {}",
                chatById.size(), embedding == null ? "无" : embedding.embeddingModelKey());
        return new Snapshot(Map.copyOf(chatById), Map.copyOf(chatByProviderModel), embedding);
    }

    private static String providerModelKey(Long providerId, String modelCode) {
        return providerId + "\u0000" + modelCode;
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

    private record Snapshot(Map<Long, AiModelConfig> chatById,
                            Map<String, AiModelConfig> chatByProviderModel,
                            AiModelConfig embedding) {
    }
}

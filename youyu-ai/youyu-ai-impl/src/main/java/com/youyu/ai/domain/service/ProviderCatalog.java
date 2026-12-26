package com.youyu.ai.domain.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.ai.constant.AiCacheSync;
import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.repository.AiProviderConfigRepository;
import com.youyu.common.i18n.AssertBusiness;
import com.youyu.framework.cache.sync.core.CacheCleanHandler;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 提供商目录（领域服务）：按编码或主键取当前可用的提供商配置。
 * <p>
 * 不维护“默认提供商”：所有模型调用都从 {@code yy_ai_model_config} 的 {@code provider_id} 解析出提供商。
 * 本地缓存由本类自己持有（Caffeine，懒加载 + 首次访问回源 DB），写后广播即时失效。
 */
@Slf4j
@Service
public class ProviderCatalog implements CacheCleanHandler {

    private static final String CACHE_KEY = "providers";

    /** 10 分钟兜底过期：广播丢失时最多脏 10 分钟，正常路径都会即时失效 */
    private final Cache<String, Snapshot> cache = Caffeine.newBuilder()
            .expireAfterWrite(10, TimeUnit.MINUTES)
            .maximumSize(1)
            .build();

    @Resource
    private AiProviderConfigRepository repository;

    /**
     * 按编码取可用提供商配置。
     *
     * @throws com.youyu.common.exception.BusinessFaultException 未配置任何可用提供商 / 指定编码不可用
     */
    public AiProviderConfig require(String providerCode) {
        Snapshot snapshot = snapshot();
        AssertBusiness.assertFalse(snapshot.configs().isEmpty(), AiI18nKey.AI_NOT_CONFIGURED);
        return AssertBusiness.assertNotNull(providerCode == null ? null : snapshot.configs().get(providerCode),
                AiI18nKey.AI_PROVIDER_NOT_AVAILABLE, providerCode);
    }

    /**
     * 按主键取可用提供商配置（模型表用 {@code provider_id} 关联）。
     *
     * @throws com.youyu.common.exception.BusinessFaultException 未配置任何可用提供商 / 指定提供商不可用
     */
    public AiProviderConfig requireById(Long providerId) {
        Snapshot snapshot = snapshot();
        AssertBusiness.assertFalse(snapshot.configs().isEmpty(), AiI18nKey.AI_NOT_CONFIGURED);
        return AssertBusiness.assertNotNull(providerId == null ? null : snapshot.byId().get(providerId),
                AiI18nKey.AI_PROVIDER_NOT_AVAILABLE, String.valueOf(providerId));
    }

    /**
     * 当前可用提供商编码（按编码排序，只读快照视图）。
     */
    public List<String> availableCodes() {
        List<String> codes = new ArrayList<>(snapshot().configs().keySet());
        codes.sort(String::compareTo);
        return codes;
    }

    /**
     * 失效本地快照：只清 Caffeine，不查库；下次访问才回源 DB。
     */
    public void refresh() {
        cache.invalidateAll();
    }

    private Snapshot snapshot() {
        return cache.get(CACHE_KEY, key -> load());
    }

    /**
     * 回源：只收「启用 + 有 key」的提供商。
     */
    private Snapshot load() {
        List<AiProviderConfig> all = repository.findEnabled();
        Map<String, AiProviderConfig> next = new HashMap<>();
        Map<Long, AiProviderConfig> byId = new HashMap<>();
        for (AiProviderConfig config : all) {
            if (!config.usable()) {
                log.warn("AI 提供商 [{}] 未启用或未配置 api-key，跳过", config.getProviderCode());
                continue;
            }
            next.put(config.getProviderCode(), config);
            if (config.getId() != null) {
                byId.put(config.getId(), config);
            }
        }
        Snapshot snapshot = new Snapshot(Map.copyOf(next), Map.copyOf(byId));
        log.info("AI 提供商目录已加载，可用数量: {}", snapshot.configs().size());
        return snapshot;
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
        log.info("收到缓存同步消息 [{}:{}]，失效 AI 提供商快照，cacheKey: {}", type, subType, cacheKey);
        refresh();
    }

    /**
     * 一次回源的完整快照。
     */
    private record Snapshot(Map<String, AiProviderConfig> configs, Map<Long, AiProviderConfig> byId) {
    }
}
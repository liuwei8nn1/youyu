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
 * 提供商目录（领域服务）：按编码取当前可用的提供商配置。
 * <p>
 * 本地缓存由本类自己持有（Caffeine，懒加载 + 首次访问回源 DB），所以由本类实现
 * {@link CacheCleanHandler}——谁持有缓存谁负责失效，不额外拆转发监听器。
 * TTL 只是兜底：正常路径靠写后广播或本机 {@link #refresh()} 立即失效。
 * <p>
 * 默认提供商规则：恰好一个 {@code is_default}；只启用一个时它就是默认；
 * 多个启用却没标默认视为配置错误，绝不"取第一个"。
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
     * 取提供商配置；{@code providerCode} 为空表示取默认提供商。
     *
     * @throws com.youyu.common.exception.BusinessFaultException 未配置任何可用提供商 / 默认不唯一 / 指定编码不可用
     */
    public AiProviderConfig require(String providerCode) {
        Snapshot snapshot = snapshot();
        AssertBusiness.assertFalse(snapshot.configs().isEmpty(), AiI18nKey.AI_NOT_CONFIGURED);
        String code = providerCode;
        if (code == null || code.isBlank()) {
            // 取默认：取不到说明配置坏了（多个启用又没标默认），不是参数问题
            code = AssertBusiness.assertNotNull(snapshot.defaultProviderCode(),
                    AiI18nKey.AI_DEFAULT_PROVIDER_AMBIGUOUS);
        }
        // 显式编码取不到 = 该 provider 被停用/删除后仍有路由指向它
        return AssertBusiness.assertNotNull(snapshot.configs().get(code),
                AiI18nKey.AI_PROVIDER_NOT_AVAILABLE, code);
    }

    /**
     * 按主键取可用的提供商配置（模型表用 {@code provider_id} 关联）。
     *
     * @throws com.youyu.common.exception.BusinessFaultException 未配置任何可用提供商 / 指定的提供商不可用
     */
    public AiProviderConfig requireById(Long providerId) {
        Snapshot snapshot = snapshot();
        AssertBusiness.assertFalse(snapshot.configs().isEmpty(), AiI18nKey.AI_NOT_CONFIGURED);
        return AssertBusiness.assertNotNull(providerId == null ? null : snapshot.byId().get(providerId),
                AiI18nKey.AI_PROVIDER_NOT_AVAILABLE, String.valueOf(providerId));
    }

    /**
     * 当前可用提供商编码，按编码排序。
     * <p>
     * 只读快照视图：单测用它断言「哪些 provider 进了快照」；管理端以后要展示「当前可用」也走这里，
     * 不要绕过目录直接查库。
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
     * 回源：只收「启用 + 有 key」的提供商，并计算默认项。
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
        Snapshot snapshot = new Snapshot(Map.copyOf(next), Map.copyOf(byId), resolveDefault(all));
        log.info("AI 提供商目录已加载，可用数量: {}，默认: {}", snapshot.configs().size(),
                snapshot.defaultProviderCode());
        return snapshot;
    }

    /**
     * 默认 provider：恰好一个 is_default；没有标默认但只启用一个时用它；
     * 多个启用又没标默认视为配置错误（返回 null，调用时抛明确异常），绝不"取第一个"。
     */
    private String resolveDefault(List<AiProviderConfig> all) {
        List<String> usable = new ArrayList<>();
        List<String> defaults = new ArrayList<>();
        for (AiProviderConfig config : all) {
            if (!config.usable()) {
                continue;
            }
            usable.add(config.getProviderCode());
            if (config.isDefaultProvider()) {
                defaults.add(config.getProviderCode());
            }
        }
        if (defaults.size() == 1) {
            return defaults.get(0);
        }
        if (defaults.size() > 1) {
            log.error("检测到多个默认 AI 提供商: {}，请只保留一个 is_default=1", defaults);
            return null;
        }
        if (usable.size() == 1) {
            return usable.get(0);
        }
        if (usable.size() > 1) {
            log.error("启用了多个 AI 提供商但未指定默认: {}，请在 yy_ai_provider_config 设置 is_default=1", usable);
        }
        return null;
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
    private record Snapshot(Map<String, AiProviderConfig> configs, Map<Long, AiProviderConfig> byId,
                            String defaultProviderCode) {
    }
}

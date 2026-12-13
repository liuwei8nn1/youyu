package com.youyu.ai.infrastructure.external.registry;

import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.ai.constant.AiCacheSync;
import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.repository.AiProviderConfigRepository;
import com.youyu.ai.infrastructure.external.chat.ChatClientFactory;
import com.youyu.common.exception.DomainException;
import com.youyu.common.i18n.I18N;
import com.youyu.common.model.Result;
import com.youyu.framework.cache.sync.core.CacheCleanHandler;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * AI 提供商注册表：{@code provider_code → ChatClient}，懒加载 + 原子替换。
 * <p>
 * 设计要点：
 * <ul>
 *   <li>不再在启动期构建客户端 —— 表空也能启动，接口返回 {@code AI_NOT_CONFIGURED}；</li>
 *   <li>每次 {@link #refresh()} 只重建 {@code config_version} 变化的 provider，
 *       其余复用旧实例（避免配置改一条、全部客户端重建）；</li>
 *   <li>读侧无锁：刷新完成后整体替换 volatile 快照，调用方不会看到半成品；</li>
 *   <li>无 key / 未启用的 provider 不进注册表，避免把配置错误暴露成用户请求失败；</li>
 *   <li>配置变更靠框架 CacheSync 广播（本类即 {@link CacheCleanHandler}），
 *       不再自建 Redis 发布订阅和定时轮询。</li>
 * </ul>
 */
@Slf4j
@Component
public class ProviderRegistry implements CacheCleanHandler {

    @Resource
    private AiProviderConfigRepository repository;

    @Resource
    private ChatClientFactory chatClientFactory;

    private volatile Map<String, Entry> entries = Map.of();
    private volatile String defaultProviderCode;

    @PostConstruct
    public void init() {
        refresh();
    }

    /**
     * 重新加载提供商配置。由 CacheSync 失效消息和启动初始化调用。
     */
    public synchronized void refresh() {
        List<AiProviderConfig> configs = repository.findEnabled();
        Map<String, Entry> next = new HashMap<>();
        for (AiProviderConfig config : configs) {
            if (!config.usable()) {
                log.warn("AI 提供商 [{}] 未启用或未配置 api-key，跳过", config.getProviderCode());
                continue;
            }
            Entry cached = entries.get(config.getProviderCode());
            if (cached != null && cached.configVersion == config.getConfigVersion()) {
                next.put(config.getProviderCode(), cached);
                continue;
            }
            try {
                next.put(config.getProviderCode(), new Entry(config.getConfigVersion(), config.getModel(),
                        config.getInputPricePer1k(), config.getOutputPricePer1k(),
                        chatClientFactory.create(config)));
                log.info("AI 提供商 [{}] 已加载，模型: {}, 版本: {}", config.getProviderCode(), config.getModel(),
                        config.getConfigVersion());
            } catch (Exception e) {
                // 单个 provider 配错不能拖垮整个注册表：跳过并保留其他可用项
                log.error("AI 提供商 [{}] 初始化失败", config.getProviderCode(), e);
            }
        }
        this.entries = Map.copyOf(next);
        this.defaultProviderCode = resolveDefault(configs);
        log.info("AI 提供商注册表已刷新，可用数量: {}，默认: {}", entries.size(), defaultProviderCode);
    }

    /**
     * 取提供商客户端；{@code providerCode} 为空表示走默认。
     *
     * @throws DomainException 未配置任何可用 provider / 默认不唯一 / 指定 code 不可用
     */
    public ProviderClient client(String providerCode) {
        Map<String, Entry> snapshot = this.entries;
        if (snapshot.isEmpty()) {
            throw new DomainException(Result.BUSINESS_ERROR, I18N.msg(AiI18nKey.AI_NOT_CONFIGURED));
        }
        String code = providerCode;
        if (code == null || code.isBlank()) {
            code = this.defaultProviderCode;
            if (code == null) {
                throw new DomainException(Result.BUSINESS_ERROR,
                        I18N.msg(AiI18nKey.AI_DEFAULT_PROVIDER_AMBIGUOUS));
            }
        }
        Entry entry = snapshot.get(code);
        if (entry == null) {
            // 显式 Object[]：单个 String 参数会命中 msg(code, defaultMessage) 重载，{0} 不会被替换
            throw new DomainException(Result.BUSINESS_ERROR,
                    I18N.msg(AiI18nKey.AI_PROVIDER_NOT_AVAILABLE, new Object[] { code }));
        }
        return new ProviderClient(entry.client, code, entry.model, entry.inputPricePer1k, entry.outputPricePer1k);
    }

    /** 当前可用（已构建客户端）的提供商编码，按编码排序，仅用于排查与测试。 */
    public List<String> availableCodes() {
        List<String> codes = new ArrayList<>(entries.keySet());
        codes.sort(String::compareTo);
        return codes;
    }

    public String defaultProviderCode() {
        return defaultProviderCode;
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
        log.info("收到缓存同步消息 [{}:{}]，重载 AI 提供商注册表，cacheKey: {}", type, subType, cacheKey);
        refresh();
    }

    /**
     * 默认 provider：恰好一个 is_default；没有标默认但只启用一个时用它；
     * 多个启用又没标默认视为配置错误（返回 null，调用时抛明确异常），绝不"取第一个"。
     */
    private String resolveDefault(List<AiProviderConfig> configs) {
        List<String> usable = new ArrayList<>();
        List<String> defaults = new ArrayList<>();
        for (AiProviderConfig config : configs) {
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

    private record Entry(long configVersion, String model, int inputPricePer1k, int outputPricePer1k,
                         ChatClient client) {
    }
}

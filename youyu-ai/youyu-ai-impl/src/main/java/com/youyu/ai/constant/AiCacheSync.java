package com.youyu.ai.constant;

/**
 * AI 配置的缓存同步约定。
 * <p>
 * 配置存在 DB，各实例读入内存快照；DB 变更后由写入方（AI-07 管理端）通过
 * {@code CacheSyncPublisher} 发一条本类型的失效消息，持有快照的
 * {@code ProviderCatalog}、{@code SceneRouteCatalog} 与 {@code ModelCatalog} 各自失效本地 Caffeine，
 * 服务内不再自建发布订阅或轮询。
 */
public final class AiCacheSync {

    /** 缓存同步消息类型：AI 服务 */
    public static final String TYPE = "ai";

    /** 缓存同步消息子类型：AI 配置整体（提供商 + 场景路由同一条消息一起重载） */
    public static final String SUB_TYPE = "config";

    /** 缓存键，仅用于排查定位消息来自哪里 */
    public static final String CACHE_KEY = "ai:config";

    private AiCacheSync() {
    }
}

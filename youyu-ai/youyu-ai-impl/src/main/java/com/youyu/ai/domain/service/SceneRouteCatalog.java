package com.youyu.ai.domain.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.youyu.ai.constant.AiCacheSync;
import com.youyu.ai.domain.model.AiSceneRoute;
import com.youyu.ai.domain.repository.AiSceneRouteRepository;
import com.youyu.framework.cache.sync.core.CacheCleanHandler;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 场景路由目录（领域服务）：按场景编码取路由配置，未配置返回 {@code null}。
 * <p>
 * 与 {@link ProviderCatalog} 同一套路：本地 Caffeine 懒加载，谁持有谁实现
 * {@link CacheCleanHandler}；选择规则不在这里，见 {@link SceneRoutePolicy}。
 */
@Slf4j
@Service
public class SceneRouteCatalog implements CacheCleanHandler {

    private static final String CACHE_KEY = "routes";

    /** 10 分钟兜底过期：广播丢失时最多脏 10 分钟，正常路径都会即时失效 */
    private final Cache<String, Map<String, AiSceneRoute>> cache = Caffeine.newBuilder()
            .expireAfterWrite(10, TimeUnit.MINUTES)
            .maximumSize(1)
            .build();

    @Resource
    private AiSceneRouteRepository repository;

    /**
     * 取某个场景的路由配置，未配置返回 {@code null}（不是错误，调用方自行兜底）。
     */
    public AiSceneRoute find(String sceneCode) {
        return routes().get(sceneCode);
    }

    /**
     * 失效本地快照：下次访问回源 DB（管理端写后本机兜底 / 收到广播时调用）。
     */
    public void refresh() {
        cache.invalidateAll();
    }

    private Map<String, AiSceneRoute> routes() {
        return cache.get(CACHE_KEY, key -> load());
    }

    private Map<String, AiSceneRoute> load() {
        List<AiSceneRoute> all = repository.findAllRoutes();
        Map<String, AiSceneRoute> next = new HashMap<>();
        for (AiSceneRoute route : all) {
            next.put(route.getSceneCode(), route);
        }
        Map<String, AiSceneRoute> snapshot = Map.copyOf(next);
        log.info("AI 场景路由已加载，数量: {}，场景: {}", snapshot.size(), snapshot.keySet());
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
        log.info("收到缓存同步消息 [{}:{}]，失效 AI 场景路由快照，cacheKey: {}", type, subType, cacheKey);
        refresh();
    }
}

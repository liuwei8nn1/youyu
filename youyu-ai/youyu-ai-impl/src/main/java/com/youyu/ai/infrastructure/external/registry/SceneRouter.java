package com.youyu.ai.infrastructure.external.registry;

import com.youyu.ai.constant.AiCacheSync;
import com.youyu.ai.domain.model.AiScene;
import com.youyu.ai.domain.model.AiSceneRoute;
import com.youyu.ai.domain.repository.AiSceneRouteRepository;
import com.youyu.framework.cache.sync.core.CacheCleanHandler;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 场景路由：把业务场景解析成「用哪个 provider、覆盖什么参数」。
 * <p>
 * 解析顺序：场景自己的路由 → {@link AiScene#DEFAULT} 路由 → 注册表默认 provider。
 * 场景未配置不是错误，属于允许的兜底路径；指向不存在的 provider 才在取客户端时报错。
 * <p>
 * 路由同样存在 DB，变更通过框架 CacheSync 广播（本类即 {@link CacheCleanHandler}）触发重载。
 */
@Slf4j
@Component
public class SceneRouter implements CacheCleanHandler {

    @Resource
    private AiSceneRouteRepository repository;

    private volatile Map<String, AiSceneRoute> routes = Map.of();

    @PostConstruct
    public void init() {
        refresh();
    }

    public synchronized void refresh() {
        List<AiSceneRoute> all = repository.findAllRoutes();
        Map<String, AiSceneRoute> next = new HashMap<>();
        for (AiSceneRoute route : all) {
            next.put(route.getSceneCode(), route);
        }
        this.routes = Map.copyOf(next);
        log.info("AI 场景路由已刷新，数量: {}，场景: {}", routes.size(), routes.keySet());
    }

    public ResolvedChatTarget resolve(AiScene scene) {
        Map<String, AiSceneRoute> snapshot = this.routes;
        AiSceneRoute route = snapshot.get(scene.getCode());
        if (route == null && scene != AiScene.DEFAULT) {
            route = snapshot.get(AiScene.DEFAULT.getCode());
        }
        if (route == null) {
            return new ResolvedChatTarget(null, null, null, null, null);
        }
        return new ResolvedChatTarget(route.getProviderCode(), route.getModelOverride(), route.getTemperature(),
                route.getMaxTokens(), route.getFallbackCode());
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
        log.info("收到缓存同步消息 [{}:{}]，重载 AI 场景路由，cacheKey: {}", type, subType, cacheKey);
        refresh();
    }
}

package com.youyu.ai.domain.service;

import com.youyu.ai.domain.model.AiScene;
import com.youyu.ai.domain.model.AiSceneRoute;
import com.youyu.ai.domain.model.SceneRouteTarget;

/**
 * 场景路由规则（纯领域逻辑，不碰缓存、不碰 Spring）。
 * <p>
 * 解析顺序：场景自己的路由 → {@link AiScene#DEFAULT} 路由 → 未配置（返回空目标，
 * 由选择服务继续按启用 CHAT 模型排序取第一个）。
 */
public final class SceneRoutePolicy {

    private SceneRoutePolicy() {
    }

    /**
     * 计算场景路由目标。
     *
     * @param scene        业务场景
     * @param sceneRoute   该场景自己的路由，可空
     * @param defaultRoute {@code DEFAULT} 场景的路由，可空
     */
    public static SceneRouteTarget resolve(AiScene scene, AiSceneRoute sceneRoute, AiSceneRoute defaultRoute) {
        AiSceneRoute route = sceneRoute;
        if (route == null && scene != AiScene.DEFAULT) {
            route = defaultRoute;
        }
        if (route == null) {
            return SceneRouteTarget.empty();
        }
        return new SceneRouteTarget(route.getModelId(), route.getTemperature(), route.getMaxTokens());
    }
}
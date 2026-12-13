package com.youyu.ai.domain.service;

import com.youyu.ai.domain.model.AiScene;
import com.youyu.ai.domain.model.AiSceneRoute;
import com.youyu.ai.domain.model.ChatTarget;

/**
 * 场景路由规则（纯领域逻辑，不碰缓存、不碰 Spring）。
 * <p>
 * 解析顺序：场景自己的路由 → {@link AiScene#DEFAULT} 路由 → 全部走默认；
 * 场景未配置不是错误，属于允许的兜底路径。
 */
public final class SceneRoutePolicy {

    private SceneRoutePolicy() {
    }

    /**
     * 计算场景目标。
     *
     * @param scene        业务场景
     * @param sceneRoute   该场景自己的路由，可空
     * @param defaultRoute {@code DEFAULT} 场景的路由，可空
     */
    public static ChatTarget resolve(AiScene scene, AiSceneRoute sceneRoute, AiSceneRoute defaultRoute) {
        AiSceneRoute route = sceneRoute;
        if (route == null && scene != AiScene.DEFAULT) {
            route = defaultRoute;
        }
        if (route == null) {
            return ChatTarget.empty();
        }
        return new ChatTarget(route.getProviderCode(), route.getModelOverride(), route.getTemperature(),
                route.getMaxTokens(), route.getFallbackCode());
    }
}

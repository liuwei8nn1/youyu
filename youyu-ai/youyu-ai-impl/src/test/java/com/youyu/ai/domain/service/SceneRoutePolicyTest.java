package com.youyu.ai.domain.service;

import com.youyu.ai.domain.model.AiScene;
import com.youyu.ai.domain.model.AiSceneRoute;
import com.youyu.ai.domain.model.ChatTarget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 场景路由规则（纯逻辑）：场景自己的路由优先，未命中走 DEFAULT，再没有就交给默认提供商。
 */
class SceneRoutePolicyTest {

    @Test
    @DisplayName("没有任何路由：空目标，由默认提供商兜底")
    void emptyRoutesFallThroughToDefaultProvider() {
        ChatTarget target = SceneRoutePolicy.resolve(AiScene.PRODUCT_DESC, null, null);

        assertNull(target.providerCode());
        assertNull(target.model());
    }

    @Test
    @DisplayName("命中场景路由：provider 与参数覆盖都带出来")
    void sceneRouteWins() {
        ChatTarget target = SceneRoutePolicy.resolve(AiScene.PRODUCT_DESC,
                route("PRODUCT_DESC", "zhipu", "glm-4-plus", 0.2, 512), null);

        assertEquals("zhipu", target.providerCode());
        assertEquals("glm-4-plus", target.model());
        assertEquals(0.2, target.temperature());
        assertEquals(512, target.maxTokens());
    }

    @Test
    @DisplayName("场景未配置：走 DEFAULT 路由")
    void missingSceneFallsBackToDefaultRoute() {
        ChatTarget target = SceneRoutePolicy.resolve(AiScene.PRODUCT_DESC, null,
                route("DEFAULT", "deepseek", null, null, null));

        assertEquals("deepseek", target.providerCode());
    }

    @Test
    @DisplayName("DEFAULT 场景自己没配置：不会拿 DEFAULT 再兜一次")
    void defaultSceneWithoutRouteIsEmpty() {
        ChatTarget target = SceneRoutePolicy.resolve(AiScene.DEFAULT, null,
                route("DEFAULT", "deepseek", null, null, null));

        assertNull(target.providerCode());
    }

    private AiSceneRoute route(String scene, String provider, String model, Double temperature, Integer maxTokens) {
        return AiSceneRoute.restore(scene, provider, null, model, temperature, maxTokens, null, 1L);
    }
}

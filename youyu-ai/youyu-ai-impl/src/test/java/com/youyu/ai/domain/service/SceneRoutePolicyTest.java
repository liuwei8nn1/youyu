package com.youyu.ai.domain.service;

import com.youyu.ai.domain.model.AiScene;
import com.youyu.ai.domain.model.AiSceneRoute;
import com.youyu.ai.domain.model.SceneRouteTarget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 场景路由规则（纯逻辑）：场景自己的路由优先，未命中走 DEFAULT，再没有交给模型选择服务兜底。
 */
class SceneRoutePolicyTest {

    @Test
    @DisplayName("没有任何路由：空目标，由模型选择服务取第一个启用 CHAT 模型")
    void emptyRoutesReturnEmptyTarget() {
        SceneRouteTarget target = SceneRoutePolicy.resolve(AiScene.PRODUCT_DESC, null, null);

        assertFalse(target.configured());
        assertNull(target.modelId());
        assertNull(target.temperature());
        assertNull(target.maxTokens());
    }

    @Test
    @DisplayName("命中场景路由：模型 ID 与参数覆盖都带出来")
    void sceneRouteWins() {
        SceneRouteTarget target = SceneRoutePolicy.resolve(AiScene.PRODUCT_DESC,
                route("PRODUCT_DESC", 11L, 0.2, 512), null);

        assertTrue(target.configured());
        assertEquals(11L, target.modelId());
        assertEquals(0.2, target.temperature());
        assertEquals(512, target.maxTokens());
    }

    @Test
    @DisplayName("场景未配置：走 DEFAULT 路由")
    void missingSceneFallsBackToDefaultRoute() {
        SceneRouteTarget target = SceneRoutePolicy.resolve(AiScene.PRODUCT_DESC, null,
                route("DEFAULT", 21L, null, null));

        assertEquals(21L, target.modelId());
        assertNull(target.temperature());
        assertNull(target.maxTokens());
    }

    @Test
    @DisplayName("DEFAULT 场景自己没配置：不会拿 DEFAULT 再兜一次")
    void defaultSceneWithoutRouteIsEmpty() {
        SceneRouteTarget target = SceneRoutePolicy.resolve(AiScene.DEFAULT, null,
                route("DEFAULT", 21L, null, null));

        assertFalse(target.configured());
    }

    private AiSceneRoute route(String scene, Long modelId, Double temperature, Integer maxTokens) {
        return AiSceneRoute.restore(scene, modelId, temperature, maxTokens, null, 1L);
    }
}
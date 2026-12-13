package com.youyu.ai.infrastructure.external.registry;

import com.youyu.ai.domain.model.AiScene;
import com.youyu.ai.domain.model.AiSceneRoute;
import com.youyu.ai.domain.repository.AiSceneRouteRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 场景路由：场景自己的路由优先，未命中走 DEFAULT，再没有就交给注册表默认。
 */
class SceneRouterTest {

    @Test
    @DisplayName("没有任何路由：全部返回空，由注册表默认兜底")
    void emptyRoutesFallThroughToRegistry() {
        SceneRouter router = newRouter(mockRoutes(List::of));
        router.refresh();

        ResolvedChatTarget target = router.resolve(AiScene.PRODUCT_DESC);

        assertNull(target.providerCode());
        assertNull(target.model());
    }

    @Test
    @DisplayName("命中场景路由：provider 与参数覆盖都带出来")
    void sceneRouteWins() {
        SceneRouter router = newRouter(mockRoutes(() -> List.of(route("PRODUCT_DESC", "zhipu", "glm-4-plus", 0.2, 512))));
        router.refresh();

        ResolvedChatTarget target = router.resolve(AiScene.PRODUCT_DESC);

        assertEquals("zhipu", target.providerCode());
        assertEquals("glm-4-plus", target.model());
        assertEquals(0.2, target.temperature());
        assertEquals(512, target.maxTokens());
    }

    @Test
    @DisplayName("场景未配置：走 DEFAULT 路由")
    void missingSceneFallsBackToDefault() {
        SceneRouter router = newRouter(mockRoutes(() -> List.of(route("DEFAULT", "deepseek", null, null, null))));
        router.refresh();

        ResolvedChatTarget target = router.resolve(AiScene.PRODUCT_DESC);

        assertEquals("deepseek", target.providerCode());
    }

    @Test
    @DisplayName("refresh 后路由整体替换，旧配置不再被使用")
    void refreshReplacesSnapshot() {
        List<AiSceneRoute> routes = new ArrayList<>(List.of(route("DEFAULT", "old", null, null, null)));
        SceneRouter router = newRouter(mockRoutes(() -> routes));
        router.refresh();
        assertEquals("old", router.resolve(AiScene.DEFAULT).providerCode());

        routes.set(0, route("DEFAULT", "new", null, null, null));
        router.refresh();

        assertEquals("new", router.resolve(AiScene.DEFAULT).providerCode());
    }

    private SceneRouter newRouter(AiSceneRouteRepository repository) {
        SceneRouter router = new SceneRouter();
        ReflectionTestUtils.setField(router, "repository", repository);
        return router;
    }

    /**
     * 只有一个方法的仓储可以用 lambda；接口长起来之后统一用 {@link #mockRoutes} 构造，
     * 免得每次加方法都来改测试。
     */
    private static AiSceneRouteRepository mockRoutes(Supplier<List<AiSceneRoute>> supplier) {
        AiSceneRouteRepository repository = mock(AiSceneRouteRepository.class);
        when(repository.findAllRoutes()).thenAnswer(invocation -> supplier.get());
        return repository;
    }

    private AiSceneRoute route(String scene, String provider, String model, Double temperature, Integer maxTokens) {
        return AiSceneRoute.restore(scene, provider, null, model, temperature, maxTokens, null, 1L);
    }
}

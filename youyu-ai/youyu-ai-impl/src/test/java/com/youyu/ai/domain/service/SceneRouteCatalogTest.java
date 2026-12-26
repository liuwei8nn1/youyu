package com.youyu.ai.domain.service;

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
 * 场景路由快照：懒加载、查询、按广播失效后重新回源。
 */
class SceneRouteCatalogTest {

    @Test
    @DisplayName("未配置的场景返回 null，交给上层兜底")
    void missingSceneReturnsNull() {
        SceneRouteCatalog catalog = newCatalog(List::of);

        assertNull(catalog.find("PRODUCT_DESC"));
    }

    @Test
    @DisplayName("refresh 后重新回源，旧快照不再被使用")
    void refreshReloadsSnapshot() {
        List<AiSceneRoute> routes = new ArrayList<>(List.of(route("DEFAULT", 101L)));
        SceneRouteCatalog catalog = newCatalog(() -> routes);
        assertEquals(101L, catalog.find("DEFAULT").getModelId());

        routes.set(0, route("DEFAULT", 202L));
        catalog.cacheSync("ai", "config", "ai:config", null);

        assertEquals(202L, catalog.find("DEFAULT").getModelId());
    }

    private SceneRouteCatalog newCatalog(Supplier<List<AiSceneRoute>> supplier) {
        SceneRouteCatalog catalog = new SceneRouteCatalog();
        AiSceneRouteRepository repository = mock(AiSceneRouteRepository.class);
        when(repository.findAllRoutes()).thenAnswer(invocation -> supplier.get());
        ReflectionTestUtils.setField(catalog, "repository", repository);
        return catalog;
    }

    private AiSceneRoute route(String scene, Long modelId) {
        return AiSceneRoute.restore(scene, modelId, null, null, null, 1L);
    }
}

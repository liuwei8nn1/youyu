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
        List<AiSceneRoute> routes = new ArrayList<>(List.of(route("DEFAULT", "old")));
        SceneRouteCatalog catalog = newCatalog(() -> routes);
        assertEquals("old", catalog.find("DEFAULT").getProviderCode());

        routes.set(0, route("DEFAULT", "new"));
        catalog.cacheSync("ai", "config", "ai:config", null);

        assertEquals("new", catalog.find("DEFAULT").getProviderCode());
    }

    private SceneRouteCatalog newCatalog(Supplier<List<AiSceneRoute>> supplier) {
        SceneRouteCatalog catalog = new SceneRouteCatalog();
        AiSceneRouteRepository repository = mock(AiSceneRouteRepository.class);
        when(repository.findAllRoutes()).thenAnswer(invocation -> supplier.get());
        ReflectionTestUtils.setField(catalog, "repository", repository);
        return catalog;
    }

    private AiSceneRoute route(String scene, String provider) {
        return AiSceneRoute.restore(scene, provider, null, null, null, null, null, 1L);
    }
}

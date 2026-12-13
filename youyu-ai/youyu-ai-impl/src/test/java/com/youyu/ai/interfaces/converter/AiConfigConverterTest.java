package com.youyu.ai.interfaces.converter;

import com.youyu.ai.domain.model.AiSceneRoute;
import com.youyu.ai.interfaces.vo.AiSceneRouteVO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 管理端视图转换：防止 MapStruct 把「场景中文名」的转换方法套到编码字段上。
 */
class AiConfigConverterTest {

    @Test
    @DisplayName("场景路由转视图：编码保持原值，只有 sceneName 出中文名")
    void toRouteVO_keepsSceneCode() {
        AiSceneRoute route = AiSceneRoute.restore("PRODUCT_DESC", "dashscope", null, null, 0.7, 800, 0, 2L);

        AiSceneRouteVO vo = AiConfigConverter.INSTANCE.toRouteVO(route);

        assertEquals("PRODUCT_DESC", vo.getSceneCode());
        assertEquals("商品文案", vo.getSceneName());
        assertEquals("dashscope", vo.getProviderCode());
        assertEquals(2L, vo.getConfigVersion());
    }
}

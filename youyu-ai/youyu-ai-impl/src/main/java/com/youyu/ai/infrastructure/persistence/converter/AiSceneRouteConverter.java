package com.youyu.ai.infrastructure.persistence.converter;

import com.youyu.ai.domain.model.AiSceneRoute;
import com.youyu.ai.infrastructure.persistence.entity.AiSceneRouteDO;

import java.math.BigDecimal;

/**
 * AI 场景路由 DO ↔ 领域模型转换（仅 persistence 层使用）。
 */
public final class AiSceneRouteConverter {

    private AiSceneRouteConverter() {
    }

    public static AiSceneRoute toModel(AiSceneRouteDO routeDO) {
        if (routeDO == null) {
            return null;
        }
        AiSceneRoute route = AiSceneRoute.restore(
                routeDO.getSceneCode(),
                routeDO.getModelId(),
                toDouble(routeDO.getTemperature()),
                routeDO.getMaxTokens(),
                routeDO.getDailyQuota(),
                routeDO.getConfigVersion() == null ? 0L : routeDO.getConfigVersion());
        route.setId(routeDO.getId());
        return route;
    }

    public static AiSceneRouteDO toDO(AiSceneRoute route) {
        if (route == null) {
            return null;
        }
        AiSceneRouteDO routeDO = new AiSceneRouteDO();
        routeDO.setId(route.getId());
        routeDO.setSceneCode(route.getSceneCode());
        routeDO.setModelId(route.getModelId());
        routeDO.setTemperature(route.getTemperature() == null ? null : BigDecimal.valueOf(route.getTemperature()));
        routeDO.setMaxTokens(route.getMaxTokens());
        routeDO.setDailyQuota(route.getDailyQuota());
        routeDO.setConfigVersion(route.getConfigVersion());
        return routeDO;
    }

    private static Double toDouble(BigDecimal value) {
        return value == null ? null : value.doubleValue();
    }
}
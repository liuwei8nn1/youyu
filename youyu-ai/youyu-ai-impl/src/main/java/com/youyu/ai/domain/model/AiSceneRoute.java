package com.youyu.ai.domain.model;

import lombok.Getter;

/**
 * AI 场景路由（领域模型）：某个业务场景该用哪个 provider、要不要覆盖模型参数、要不要降级。
 * <p>
 * 场景本身没有路由记录时由 {@link AiScene#DEFAULT} 兜底；连 DEFAULT 也没有则由注册表的默认 provider 兜底。
 */
@Getter
public class AiSceneRoute {

    private Long id;
    private String sceneCode;
    private String providerCode;
    private String fallbackCode;
    private String modelOverride;
    private Double temperature;
    private Integer maxTokens;
    private Integer dailyQuota;
    private long configVersion;

    private AiSceneRoute() {
    }

    /**
     * 新建路由：版本从 1 开始。
     */
    public static AiSceneRoute create(String sceneCode, String providerCode, String fallbackCode,
                                      String modelOverride, Double temperature, Integer maxTokens,
                                      Integer dailyQuota) {
        AiSceneRoute route = new AiSceneRoute();
        route.sceneCode = sceneCode;
        route.providerCode = providerCode;
        route.fallbackCode = fallbackCode;
        route.modelOverride = modelOverride;
        route.temperature = temperature;
        route.maxTokens = maxTokens;
        route.dailyQuota = dailyQuota;
        route.configVersion = 1L;
        return route;
    }

    /**
     * 从持久化状态还原。
     */
    public static AiSceneRoute restore(String sceneCode, String providerCode, String fallbackCode,
                                       String modelOverride, Double temperature, Integer maxTokens,
                                       Integer dailyQuota, long configVersion) {
        AiSceneRoute route = new AiSceneRoute();
        route.sceneCode = sceneCode;
        route.providerCode = providerCode;
        route.fallbackCode = fallbackCode;
        route.modelOverride = modelOverride;
        route.temperature = temperature;
        route.maxTokens = maxTokens;
        route.dailyQuota = dailyQuota;
        route.configVersion = configVersion;
        return route;
    }

    /**
     * 回填主键（持久化层用）。
     */
    public void setId(Long id) {
        this.id = id;
    }

    /**
     * 管理端编辑：场景编码不可改（它是路由的标识），其余字段可改，版本 +1 驱动快照重载。
     */
    public void updateInfo(String providerCode, String fallbackCode, String modelOverride, Double temperature,
                           Integer maxTokens, Integer dailyQuota) {
        this.providerCode = providerCode;
        this.fallbackCode = fallbackCode;
        this.modelOverride = modelOverride;
        this.temperature = temperature;
        this.maxTokens = maxTokens;
        this.dailyQuota = dailyQuota;
        this.configVersion++;
    }
}

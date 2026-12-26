package com.youyu.ai.domain.model;

import lombok.Getter;

/**
 * AI 场景路由（领域模型）：某个业务场景指定模型并可选覆盖温度 / 最大输出 token。
 * <p>
 * 场景本身没有路由记录时由 {@link AiScene#DEFAULT} 兜底；连 DEFAULT 也没有，或路由指定的模型不可用时，
 * 取启用 CHAT 模型排序的第一个。
 */
@Getter
public class AiSceneRoute {

    private Long id;
    private String sceneCode;
    /** 场景指定模型 ID，对应 yy_ai_model_config.id（必须是 CHAT 模型） */
    private Long modelId;
    private Double temperature;
    private Integer maxTokens;
    private Integer dailyQuota;
    private long configVersion;

    private AiSceneRoute() {
    }

    /**
     * 新建路由：版本从 1 开始。
     */
    public static AiSceneRoute create(String sceneCode, Long modelId,
                                      Double temperature, Integer maxTokens, Integer dailyQuota) {
        AiSceneRoute route = new AiSceneRoute();
        route.sceneCode = sceneCode;
        route.modelId = modelId;
        route.temperature = temperature;
        route.maxTokens = maxTokens;
        route.dailyQuota = dailyQuota;
        route.configVersion = 1L;
        return route;
    }

    /**
     * 从持久化状态还原。
     */
    public static AiSceneRoute restore(String sceneCode, Long modelId,
                                       Double temperature, Integer maxTokens, Integer dailyQuota,
                                       long configVersion) {
        AiSceneRoute route = create(sceneCode, modelId, temperature, maxTokens, dailyQuota);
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
    public void updateInfo(Long modelId, Double temperature,
                           Integer maxTokens, Integer dailyQuota) {
        this.modelId = modelId;
        this.temperature = temperature;
        this.maxTokens = maxTokens;
        this.dailyQuota = dailyQuota;
        this.configVersion++;
    }
}
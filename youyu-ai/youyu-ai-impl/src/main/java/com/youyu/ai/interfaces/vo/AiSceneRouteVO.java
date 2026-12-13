package com.youyu.ai.interfaces.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * AI 场景路由视图
 */
@Data
public class AiSceneRouteVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 主键 */
    private Long id;

    /** 场景编码 */
    private String sceneCode;

    /** 场景中文名（由 {@code AiScene} 枚举给出，仅用于展示） */
    private String sceneName;

    /** 主提供商编码 */
    private String providerCode;

    /** 降级提供商编码 */
    private String fallbackCode;

    /** 场景级模型覆盖 */
    private String modelOverride;

    /** 场景级温度覆盖 */
    private Double temperature;

    /** 场景级最大输出 token */
    private Integer maxTokens;

    /** 场景级日额度 */
    private Integer dailyQuota;

    /** 配置版本 */
    private Long configVersion;
}

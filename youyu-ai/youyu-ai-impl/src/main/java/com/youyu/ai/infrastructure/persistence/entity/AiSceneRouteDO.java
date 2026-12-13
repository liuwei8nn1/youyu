package com.youyu.ai.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.youyu.framework.datasource.mybatis.LogicDeleteBaseDO;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/**
 * AI 场景路由持久化对象。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("yy_ai_scene_route")
public class AiSceneRouteDO extends LogicDeleteBaseDO {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 场景编码，如 PRODUCT_DESC / DEFAULT */
    private String sceneCode;

    /** 主提供商编码 */
    private String providerCode;

    /** 降级提供商编码，可空 */
    private String fallbackCode;

    /** 场景级模型覆盖，空则用 provider 默认模型 */
    private String modelOverride;

    /** 场景级温度覆盖 */
    private BigDecimal temperature;

    /** 场景级最大输出 token 覆盖 */
    private Integer maxTokens;

    /** 场景级日额度，空则继承全局 */
    private Integer dailyQuota;

    /** 配置版本，变更自增 */
    private Long configVersion;

    // ==================== 字段常量 ====================
    public static final String SCENE_CODE = "scene_code";
    public static final String PROVIDER_CODE = "provider_code";
    public static final String FALLBACK_CODE = "fallback_code";
    public static final String MODEL_OVERRIDE = "model_override";
    public static final String TEMPERATURE = "temperature";
    public static final String MAX_TOKENS = "max_tokens";
    public static final String DAILY_QUOTA = "daily_quota";
    public static final String CONFIG_VERSION = "config_version";
}

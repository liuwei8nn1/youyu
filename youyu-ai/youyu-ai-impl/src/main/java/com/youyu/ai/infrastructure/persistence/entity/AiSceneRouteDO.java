package com.youyu.ai.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.youyu.framework.datasource.mybatis.LogicDeleteBaseDO;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/**
 * AI 场景路由持久化对象：场景直接指向具体模型。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("yy_ai_scene_route")
public class AiSceneRouteDO extends LogicDeleteBaseDO {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 场景编码，如 PRODUCT_DESC / DEFAULT */
    private String sceneCode;

    /** 场景指定模型 ID，对应 yy_ai_model_config.id */
    private Long modelId;

    /** 场景级温度覆盖；可清空，更新时显式写 NULL */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private BigDecimal temperature;

    /** 场景级最大输出 token 覆盖；可清空，更新时显式写 NULL */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Integer maxTokens;

    /** 场景级日额度，空则继承全局；可清空，更新时显式写 NULL */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Integer dailyQuota;

    /** 配置版本，变更自增 */
    private Long configVersion;

    // ==================== 字段常量 ====================
    public static final String SCENE_CODE = "scene_code";
    public static final String MODEL_ID = "model_id";
    public static final String TEMPERATURE = "temperature";
    public static final String MAX_TOKENS = "max_tokens";
    public static final String DAILY_QUOTA = "daily_quota";
    public static final String CONFIG_VERSION = "config_version";
}
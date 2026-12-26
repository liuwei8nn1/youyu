package com.youyu.ai.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.youyu.framework.datasource.mybatis.LogicDeleteBaseDO;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * AI 模型配置持久化对象。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("yy_ai_model_config")
public class AiModelConfigDO extends LogicDeleteBaseDO {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 模型类型：CHAT / EMBEDDING */
    private String modelType;

    /** 所属提供商主键 */
    private Long providerId;

    /** 模型编码（API 实际模型名，如 qwen-plus） */
    private String modelCode;

    /** 展示名 */
    private String displayName;

    /** 是否启用：0-停用，1-启用 */
    private Integer enabled;

    /** 展示排序，升序，0 表示未设置 */
    private Integer sortOrder;

    /** 自动路由权重 0-100，0 表示不参与自动路由 */
    private Integer weight;

    /** 输入单价（分/千 token）；EMBEDDING 模型即向量单价 */
    @TableField(INPUT_PRICE_PER_1K)
    private Integer inputPricePer1k;

    /** 输出单价（分/千 token）；EMBEDDING 模型不使用 */
    @TableField(OUTPUT_PRICE_PER_1K)
    private Integer outputPricePer1k;

    /** 模型级厂商参数 JSON 字符串 */
    private String vendorParams;

    /** 模型上下文窗口（token） */
    private Integer contextWindowTokens;

    /** 每次模型请求保留的历史消息条数兜底上限 */
    private Integer contextMessages;

    /** 单次用户提问内最多模型迭代次数（工具循环每多一轮工具多一次模型调用） */
    private Integer maxModelCallsPerRun;

    /** 是否启用摘要压缩：0-否，1-是 */
    private Integer summaryEnabled;

    /** 摘要触发阈值（估算 token） */
    private Integer summaryTriggerTokens;

    /** 摘要保留的最近消息条数 */
    private Integer summaryKeepMessages;

    /** 估算 token 的字符/token 比值 */
    private Integer summaryCharsPerToken;

    /** 向量维度（仅 EMBEDDING，固定 1024） */
    private Integer embeddingDimension;

    /** 配置版本，变更自增 */
    private Long configVersion;

    /** 备注；可清空，更新时显式写 NULL */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String remark;

    // ==================== 字段常量 ====================
    public static final String MODEL_TYPE = "model_type";
    public static final String PROVIDER_ID = "provider_id";
    public static final String MODEL_CODE = "model_code";
    public static final String DISPLAY_NAME = "display_name";
    public static final String ENABLED = "enabled";
    public static final String SORT_ORDER = "sort_order";
    public static final String WEIGHT = "weight";
    public static final String INPUT_PRICE_PER_1K = "input_price_per_1k";
    public static final String OUTPUT_PRICE_PER_1K = "output_price_per_1k";
    public static final String VENDOR_PARAMS = "vendor_params";
    public static final String CONTEXT_WINDOW_TOKENS = "context_window_tokens";
    public static final String CONTEXT_MESSAGES = "context_messages";
    public static final String MAX_MODEL_CALLS_PER_RUN = "max_model_calls_per_run";
    public static final String SUMMARY_ENABLED = "summary_enabled";
    public static final String SUMMARY_TRIGGER_TOKENS = "summary_trigger_tokens";
    public static final String SUMMARY_KEEP_MESSAGES = "summary_keep_messages";
    public static final String SUMMARY_CHARS_PER_TOKEN = "summary_chars_per_token";
    public static final String EMBEDDING_DIMENSION = "embedding_dimension";
    public static final String CONFIG_VERSION = "config_version";
}
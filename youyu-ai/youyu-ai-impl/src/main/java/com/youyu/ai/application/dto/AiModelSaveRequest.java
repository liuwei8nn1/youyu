package com.youyu.ai.application.dto;

import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 保存 AI 模型配置请求（{@code id} 为空即新建）。
 * <p>
 * {@code providerId + modelCode} 创建后不可修改；更新时只改展示/上下文/摘要/排序/权重/单价/厂商参数。
 */
@Data
@CheckForm
public class AiModelSaveRequest implements Form, Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private static final int CONTEXT_WINDOW_MIN = 1024;
    private static final int CONTEXT_WINDOW_MAX = 2_000_000;
    private static final int CONTEXT_MESSAGES_MIN = 0;
    private static final int CONTEXT_MESSAGES_MAX = 200;
    private static final int MAX_MODEL_CALLS_MIN = 1;
    private static final int MAX_MODEL_CALLS_MAX = 50;
    private static final int SUMMARY_TRIGGER_MIN = 1;
    private static final int SUMMARY_TRIGGER_MAX = 1_000_000;
    private static final int SUMMARY_KEEP_MIN = 1;
    private static final int SUMMARY_KEEP_MAX = 100;
    private static final int CHARS_PER_TOKEN_MIN = 1;
    private static final int CHARS_PER_TOKEN_MAX = 10;
    private static final int SORT_ORDER_MAX = 9999;
    private static final int WEIGHT_MIN = 0;
    private static final int WEIGHT_MAX = 100;
    private static final int VENDOR_PARAMS_MAX = 2048;
    private static final int MODEL_CODE_MAX = 100;
    private static final int DISPLAY_NAME_MAX = 100;
    private static final int REMARK_MAX = 255;
    private static final int PRICE_MAX = 1_000_000;

    /** 主键；为空表示新建 */
    private Long id;

    /** 所属提供商主键，新建必填 */
    private Long providerId;

    /** 模型编码（API 实际模型名），新建必填 */
    private String modelCode;

    /** 展示名，必填 */
    private String displayName;

    /** 是否启用，默认启用 */
    private Boolean enabled;

    /** 展示排序，升序，0 表示未设置 */
    private Integer sortOrder;

    /** 自动路由权重 0-100，同排序时权重高优先 */
    private Integer weight;

    /** 模型级厂商参数 JSON，覆盖厂商级同名配置 */
    private String vendorParams;

    /** 上下文窗口（token），默认 32000 */
    private Integer contextWindowTokens;

    /** 请求保留历史条数兜底上限，0 表示不限，默认 20 */
    private Integer contextMessages;

    /** 单次用户提问内最多模型迭代次数（工具循环每多一轮工具多一次模型调用），默认 10 */
    private Integer maxModelCallsPerRun;

    /** 是否启用摘要压缩，默认启用 */
    private Boolean summaryEnabled;

    /** 摘要触发估算 token 阈值，不传时按上下文窗口的一半推导（至少 1024，且严格小于窗口） */
    private Integer summaryTriggerTokens;

    /** 摘要保留最近消息条数，默认 6 */
    private Integer summaryKeepMessages;

    /** 估算 token 的字符/token 比值，默认 2 */
    private Integer summaryCharsPerToken;

    /** 备注 */
    private String remark;

    /** 模型类型：CHAT（默认）/ EMBEDDING（知识库向量模型） */
    private String modelType;

    /** 向量维度：仅 EMBEDDING，当前只支持 1024 */
    private Integer embeddingDimension;

    /** 输入单价（分/千 token）；EMBEDDING 模型即向量单价 */
    private Integer inputPricePer1k;

    /** 输出单价（分/千 token）；EMBEDDING 模型不使用 */
    private Integer outputPricePer1k;

    @Override
    public void validate() {
        AssertParam.assertTrue(providerId != null, AiI18nKey.AI_MODEL_PROVIDER_REQUIRED);
        AssertParam.assertTrue(sortOrder == null || (sortOrder >= 0 && sortOrder <= SORT_ORDER_MAX),
                AiI18nKey.AI_SORT_ORDER_INVALID, 0, SORT_ORDER_MAX);
        AssertParam.assertTrue(weight == null || (weight >= WEIGHT_MIN && weight <= WEIGHT_MAX),
                AiI18nKey.AI_WEIGHT_INVALID, WEIGHT_MIN, WEIGHT_MAX);
        AssertParam.assertTrue(vendorParams == null || vendorParams.length() <= VENDOR_PARAMS_MAX,
                AiI18nKey.AI_FIELD_TOO_LONG, VENDOR_PARAMS_MAX);
        AssertParam.assertTrue(modelCode != null && !modelCode.isBlank(), AiI18nKey.AI_MODEL_CODE_REQUIRED);
        AssertParam.assertTrue(modelCode == null || modelCode.length() <= MODEL_CODE_MAX,
                AiI18nKey.AI_FIELD_TOO_LONG, MODEL_CODE_MAX);
        AssertParam.assertTrue(displayName != null && !displayName.isBlank(), AiI18nKey.AI_MODEL_NAME_REQUIRED);
        AssertParam.assertTrue(displayName == null || displayName.length() <= DISPLAY_NAME_MAX,
                AiI18nKey.AI_FIELD_TOO_LONG, DISPLAY_NAME_MAX);
        AssertParam.assertTrue(remark == null || remark.length() <= REMARK_MAX,
                AiI18nKey.AI_FIELD_TOO_LONG, REMARK_MAX);

        String type = modelType == null || modelType.isBlank()
                ? com.youyu.ai.domain.model.AiModelConfig.TYPE_CHAT
                : modelType.trim().toUpperCase(java.util.Locale.ROOT);
        AssertParam.assertTrue(com.youyu.ai.domain.model.AiModelConfig.TYPE_CHAT.equals(type)
                        || com.youyu.ai.domain.model.AiModelConfig.TYPE_EMBEDDING.equals(type),
                AiI18nKey.AI_MODEL_TYPE_INVALID);
        boolean embedding = com.youyu.ai.domain.model.AiModelConfig.TYPE_EMBEDDING.equals(type);
        if (embedding) {
            AssertParam.assertTrue(embeddingDimension == null
                            || embeddingDimension == com.youyu.ai.domain.model.AiModelConfig.EMBEDDING_DIMENSION,
                    AiI18nKey.AI_MODEL_EMBEDDING_DIMENSION_INVALID,
                    com.youyu.ai.domain.model.AiModelConfig.EMBEDDING_DIMENSION);
            AssertParam.assertTrue(inputPricePer1k == null
                            || (inputPricePer1k >= 0 && inputPricePer1k <= PRICE_MAX),
                    AiI18nKey.AI_MODEL_EMBEDDING_PRICE_INVALID, PRICE_MAX);
            AssertParam.assertTrue(outputPricePer1k == null || outputPricePer1k == 0,
                    AiI18nKey.AI_MODEL_PRICE_INVALID, PRICE_MAX);
            return;
        }
        AssertParam.assertTrue(
                (inputPricePer1k == null || (inputPricePer1k >= 0 && inputPricePer1k <= PRICE_MAX))
                        && (outputPricePer1k == null || (outputPricePer1k >= 0 && outputPricePer1k <= PRICE_MAX)),
                AiI18nKey.AI_MODEL_PRICE_INVALID, PRICE_MAX);
        AssertParam.assertTrue(contextWindowTokens == null
                        || (contextWindowTokens >= CONTEXT_WINDOW_MIN && contextWindowTokens <= CONTEXT_WINDOW_MAX),
                AiI18nKey.AI_MODEL_CONTEXT_WINDOW_INVALID, CONTEXT_WINDOW_MIN, CONTEXT_WINDOW_MAX);
        AssertParam.assertTrue(contextMessages == null
                        || (contextMessages >= CONTEXT_MESSAGES_MIN && contextMessages <= CONTEXT_MESSAGES_MAX),
                AiI18nKey.AI_MODEL_CONTEXT_MESSAGES_INVALID, CONTEXT_MESSAGES_MIN, CONTEXT_MESSAGES_MAX);
        AssertParam.assertTrue(maxModelCallsPerRun == null
                        || (maxModelCallsPerRun >= MAX_MODEL_CALLS_MIN && maxModelCallsPerRun <= MAX_MODEL_CALLS_MAX),
                AiI18nKey.AI_MODEL_MAX_MODEL_CALLS_INVALID, MAX_MODEL_CALLS_MIN, MAX_MODEL_CALLS_MAX);
        AssertParam.assertTrue(summaryTriggerTokens == null
                        || (summaryTriggerTokens >= SUMMARY_TRIGGER_MIN && summaryTriggerTokens <= SUMMARY_TRIGGER_MAX),
                AiI18nKey.AI_MODEL_SUMMARY_TRIGGER_INVALID, SUMMARY_TRIGGER_MIN, SUMMARY_TRIGGER_MAX);
        AssertParam.assertTrue(summaryKeepMessages == null
                        || (summaryKeepMessages >= SUMMARY_KEEP_MIN && summaryKeepMessages <= SUMMARY_KEEP_MAX),
                AiI18nKey.AI_MODEL_SUMMARY_KEEP_INVALID, SUMMARY_KEEP_MIN, SUMMARY_KEEP_MAX);
        AssertParam.assertTrue(summaryCharsPerToken == null
                        || (summaryCharsPerToken >= CHARS_PER_TOKEN_MIN && summaryCharsPerToken <= CHARS_PER_TOKEN_MAX),
                AiI18nKey.AI_MODEL_CHARS_PER_TOKEN_INVALID, CHARS_PER_TOKEN_MIN, CHARS_PER_TOKEN_MAX);
    }
}
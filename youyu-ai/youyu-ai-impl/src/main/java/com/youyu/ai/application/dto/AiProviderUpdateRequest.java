package com.youyu.ai.application.dto;

import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 编辑 AI 提供商请求
 * <p>
 * {@code apiKey} 留空表示不改密钥：页面只回显掩码，运维不填就不动原值。
 */
@Data
@CheckForm
public class AiProviderUpdateRequest implements Form, Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private static final int DISPLAY_NAME_MAX = 100;
    private static final int BASE_URL_MAX = 255;
    private static final int MODEL_MAX = 100;
    private static final int API_KEY_MAX = 512;
    private static final int REMARK_MAX = 255;
    private static final int VENDOR_PARAMS_MAX = 2048;
    private static final int SORT_ORDER_MAX = 9999;
    private static final int WEIGHT_MIN = 0;
    private static final int WEIGHT_MAX = 100;

    /** 主键，必填 */
    private Long id;

    /** 展示名，必填 */
    private String displayName;

    /** OpenAI 兼容接口地址，必填 */
    private String baseUrl;

    /** 默认模型，必填 */
    private String model;

    /** API Key 明文；留空表示保持原值 */
    private String apiKey;

    /** 是否启用 */
    private Boolean enabled;

    /** 是否设为默认 */
    private Boolean defaultProvider;

    /** 单次调用超时（毫秒） */
    private Integer timeoutMs;

    /** 最大重试次数 */
    private Integer maxRetries;

    /** 输入单价（分/千 token） */
    private Integer inputPricePer1k;

    /** 输出单价（分/千 token） */
    private Integer outputPricePer1k;

    /** 厂商级参数 JSON */
    private String vendorParams;

    /** 展示排序，升序，0 表示未设置 */
    private Integer sortOrder;

    /** 自动路由权重 0-100，0 表示不参与自动路由 */
    private Integer weight;

    /** 备注 */
    private String remark;

    @Override
    public void validate() {
        AssertParam.assertTrue(id != null, AiI18nKey.AI_PROVIDER_NOT_FOUND);
        AssertParam.assertTrue(displayName != null && !displayName.isBlank(), AiI18nKey.AI_PROVIDER_NAME_REQUIRED);
        AssertParam.assertTrue(displayName == null || displayName.length() <= DISPLAY_NAME_MAX,
                AiI18nKey.AI_FIELD_TOO_LONG, DISPLAY_NAME_MAX);
        AssertParam.assertTrue(baseUrl != null && !baseUrl.isBlank(), AiI18nKey.AI_PROVIDER_BASE_URL_REQUIRED);
        AssertParam.assertTrue(baseUrl != null && (baseUrl.startsWith("http://") || baseUrl.startsWith("https://")),
                AiI18nKey.AI_PROVIDER_BASE_URL_INVALID);
        AssertParam.assertTrue(baseUrl == null || baseUrl.length() <= BASE_URL_MAX,
                AiI18nKey.AI_FIELD_TOO_LONG, BASE_URL_MAX);
        AssertParam.assertTrue(model != null && !model.isBlank(), AiI18nKey.AI_PROVIDER_MODEL_REQUIRED);
        AssertParam.assertTrue(model == null || model.length() <= MODEL_MAX,
                AiI18nKey.AI_FIELD_TOO_LONG, MODEL_MAX);
        AssertParam.assertTrue(apiKey == null || apiKey.length() <= API_KEY_MAX,
                AiI18nKey.AI_FIELD_TOO_LONG, API_KEY_MAX);
        AssertParam.assertTrue(remark == null || remark.length() <= REMARK_MAX,
                AiI18nKey.AI_FIELD_TOO_LONG, REMARK_MAX);
        AssertParam.assertTrue(vendorParams == null || vendorParams.length() <= VENDOR_PARAMS_MAX,
                AiI18nKey.AI_FIELD_TOO_LONG, VENDOR_PARAMS_MAX);
        AssertParam.assertTrue(sortOrder == null || (sortOrder >= 0 && sortOrder <= SORT_ORDER_MAX),
                AiI18nKey.AI_SORT_ORDER_INVALID, 0, SORT_ORDER_MAX);
        AssertParam.assertTrue(weight == null || (weight >= WEIGHT_MIN && weight <= WEIGHT_MAX),
                AiI18nKey.AI_WEIGHT_INVALID, WEIGHT_MIN, WEIGHT_MAX);
        AiProviderLimits.checkNumeric(timeoutMs, maxRetries, inputPricePer1k, outputPricePer1k);
    }
}

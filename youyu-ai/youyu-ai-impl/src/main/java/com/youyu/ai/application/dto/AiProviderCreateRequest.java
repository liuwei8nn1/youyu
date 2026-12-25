package com.youyu.ai.application.dto;

import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.ai.api.constant.AiVendor;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 新增 AI 提供商请求
 */
@Data
@CheckForm
public class AiProviderCreateRequest implements Form, Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 提供商编码只允许小写字母、数字、下划线、中划线 */
    private static final Pattern CODE_PATTERN = Pattern.compile("^[a-z0-9_-]{1,64}$");

    private static final int DISPLAY_NAME_MAX = 100;
    private static final int BASE_URL_MAX = 255;
    private static final int MODEL_MAX = 100;
    private static final int API_KEY_MAX = 512;
    private static final int REMARK_MAX = 255;
    private static final int VENDOR_PARAMS_MAX = 2048;
    private static final int SORT_ORDER_MAX = 9999;
    private static final int WEIGHT_MIN = 0;
    private static final int WEIGHT_MAX = 100;
    private static final int PRESET_MODELS_MAX = 50;

    /** 编码必填 */
    private String providerCode;

    /** 展示名，必填 */
    private String displayName;

    /** OpenAI 兼容接口地址，必填 */
    private String baseUrl;

    /** 默认模型，必填 */
    private String model;

    /** 厂商标识，默认 CUSTOM；创建后不可修改 */
    private String vendor;

    /** 厂商级参数 JSON */
    private String vendorParams;

    /** 展示排序，升序，0 表示未设置 */
    private Integer sortOrder;

    /** 自动路由权重 0-100，0 表示不参与自动路由 */
    private Integer weight;

    /** 快捷加模型：按预置模型编码批量创建（可选） */
    private List<String> presetModels;

    /** API Key 明文，必填（落库前由框架加密） */
    private String apiKey;

    /** 是否启用，默认启用 */
    private Boolean enabled;

    /** 是否设为默认，默认否 */
    private Boolean defaultProvider;

    /** 单次调用超时（毫秒），默认 30000 */
    private Integer timeoutMs;

    /** 最大重试次数，默认 2 */
    private Integer maxRetries;

    /** 输入单价（分/千 token），默认 0 */
    private Integer inputPricePer1k;

    /** 输出单价（分/千 token），默认 0 */
    private Integer outputPricePer1k;

    /** 备注 */
    private String remark;

    @Override
    public void validate() {
        AssertParam.assertTrue(providerCode != null && !providerCode.isBlank(), AiI18nKey.AI_PROVIDER_CODE_REQUIRED);
        AssertParam.assertTrue(providerCode != null && CODE_PATTERN.matcher(providerCode).matches(),
                AiI18nKey.AI_PROVIDER_CODE_INVALID);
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
        AssertParam.assertTrue(apiKey != null && !apiKey.isBlank(), AiI18nKey.AI_PROVIDER_API_KEY_REQUIRED);
        AssertParam.assertTrue(apiKey == null || apiKey.length() <= API_KEY_MAX,
                AiI18nKey.AI_FIELD_TOO_LONG, API_KEY_MAX);
        AssertParam.assertTrue(remark == null || remark.length() <= REMARK_MAX,
                AiI18nKey.AI_FIELD_TOO_LONG, REMARK_MAX);
        AssertParam.assertTrue(AiVendor.isValid(vendor), AiI18nKey.AI_VENDOR_INVALID, vendor);
        AssertParam.assertTrue(vendorParams == null || vendorParams.length() <= VENDOR_PARAMS_MAX,
                AiI18nKey.AI_FIELD_TOO_LONG, VENDOR_PARAMS_MAX);
        AssertParam.assertTrue(sortOrder == null || (sortOrder >= 0 && sortOrder <= SORT_ORDER_MAX),
                AiI18nKey.AI_SORT_ORDER_INVALID, 0, SORT_ORDER_MAX);
        AssertParam.assertTrue(weight == null || (weight >= WEIGHT_MIN && weight <= WEIGHT_MAX),
                AiI18nKey.AI_WEIGHT_INVALID, WEIGHT_MIN, WEIGHT_MAX);
        AssertParam.assertTrue(presetModels == null || presetModels.size() <= PRESET_MODELS_MAX,
                AiI18nKey.AI_FIELD_TOO_LONG, PRESET_MODELS_MAX);
        if (presetModels != null) {
            for (String preset : presetModels) {
                AssertParam.assertTrue(preset != null && !preset.isBlank() && preset.length() <= MODEL_MAX,
                        AiI18nKey.AI_FIELD_TOO_LONG, MODEL_MAX);
            }
        }
        AiProviderLimits.checkNumeric(timeoutMs, maxRetries, inputPricePer1k, outputPricePer1k);
    }
}

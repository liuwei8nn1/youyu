package com.youyu.ai.application.dto;

import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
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

    /** 编码必填 */
    private String providerCode;

    /** 展示名，必填 */
    private String displayName;

    /** OpenAI 兼容接口地址，必填 */
    private String baseUrl;

    /** 默认模型，必填 */
    private String model;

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
        AiProviderLimits.checkNumeric(timeoutMs, maxRetries, inputPricePer1k, outputPricePer1k);
    }
}

package com.youyu.ai.application.dto;

import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.common.validator.ValidateException;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.regex.Pattern;

/**
 * 新增 AI 提供商请求
 */
@Data
@CheckForm(label = "新增 AI 提供商")
public class AiProviderCreateRequest implements Form, Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 提供商编码只允许小写字母、数字、下划线、中划线 */
    private static final Pattern CODE_PATTERN = Pattern.compile("^[a-z0-9_-]{1,64}$");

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
        if (providerCode == null || providerCode.isBlank()) {
            throw new ValidateException(I18N.msg(AiI18nKey.AI_PROVIDER_CODE_REQUIRED));
        }
        if (!CODE_PATTERN.matcher(providerCode).matches()) {
            throw new ValidateException(I18N.msg(AiI18nKey.AI_PROVIDER_CODE_INVALID));
        }
        if (displayName == null || displayName.isBlank()) {
            throw new ValidateException(I18N.msg(AiI18nKey.AI_PROVIDER_NAME_REQUIRED));
        }
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new ValidateException(I18N.msg(AiI18nKey.AI_PROVIDER_BASE_URL_REQUIRED));
        }
        if (!baseUrl.startsWith("http://") && !baseUrl.startsWith("https://")) {
            throw new ValidateException(I18N.msg(AiI18nKey.AI_PROVIDER_BASE_URL_INVALID));
        }
        if (model == null || model.isBlank()) {
            throw new ValidateException(I18N.msg(AiI18nKey.AI_PROVIDER_MODEL_REQUIRED));
        }
        if (apiKey == null || apiKey.isBlank()) {
            throw new ValidateException(I18N.msg(AiI18nKey.AI_PROVIDER_API_KEY_REQUIRED));
        }
        AiProviderLimits.checkNumeric(timeoutMs, maxRetries, inputPricePer1k, outputPricePer1k);
    }
}

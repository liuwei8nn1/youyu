package com.youyu.ai.application.dto;

import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.common.validator.ValidateException;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 编辑 AI 提供商请求
 * <p>
 * {@code apiKey} 留空表示不改密钥：页面只回显掩码，运维不填就不动原值。
 */
@Data
@CheckForm(label = "编辑 AI 提供商")
public class AiProviderUpdateRequest implements Form, Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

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

    /** 备注 */
    private String remark;

    @Override
    public void validate() {
        if (id == null) {
            throw new ValidateException(I18N.msg(AiI18nKey.AI_PROVIDER_NOT_FOUND));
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
        AiProviderLimits.checkNumeric(timeoutMs, maxRetries, inputPricePer1k, outputPricePer1k);
    }
}

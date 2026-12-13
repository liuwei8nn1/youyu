package com.youyu.ai.application.dto;

import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.ValidateException;

/**
 * 提供商配置的数值区间校验（新增与编辑共用，避免两处各写一套阈值）。
 */
final class AiProviderLimits {

    /** 超时下限（毫秒） */
    static final int TIMEOUT_MIN = 1000;

    /** 超时上限（毫秒） */
    static final int TIMEOUT_MAX = 300_000;

    /** 重试次数下限 */
    static final int RETRIES_MIN = 0;

    /** 重试次数上限 */
    static final int RETRIES_MAX = 5;

    private AiProviderLimits() {
    }

    /**
     * 数值列统一在这里判：{@code null} 表示用默认值，交给领域模型补，不算非法输入。
     */
    static void checkNumeric(Integer timeoutMs, Integer maxRetries, Integer inputPricePer1k,
                             Integer outputPricePer1k) {
        if (timeoutMs != null && (timeoutMs < TIMEOUT_MIN || timeoutMs > TIMEOUT_MAX)) {
            throw new ValidateException(I18N.msg(AiI18nKey.AI_PROVIDER_TIMEOUT_INVALID,
                    new Object[] { String.valueOf(TIMEOUT_MIN), String.valueOf(TIMEOUT_MAX) }));
        }
        if (maxRetries != null && (maxRetries < RETRIES_MIN || maxRetries > RETRIES_MAX)) {
            throw new ValidateException(I18N.msg(AiI18nKey.AI_PROVIDER_RETRIES_INVALID,
                    new Object[] { String.valueOf(RETRIES_MIN), String.valueOf(RETRIES_MAX) }));
        }
        if ((inputPricePer1k != null && inputPricePer1k < 0) || (outputPricePer1k != null && outputPricePer1k < 0)) {
            throw new ValidateException(I18N.msg(AiI18nKey.AI_PROVIDER_PRICE_INVALID));
        }
    }
}

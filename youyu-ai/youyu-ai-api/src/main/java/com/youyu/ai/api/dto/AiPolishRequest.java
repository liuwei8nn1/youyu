package com.youyu.ai.api.dto;

import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.common.validator.ValidateException;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.util.Set;

/**
 * AI 文本润色请求
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@CheckForm(label = "AI 文本润色")
public class AiPolishRequest implements Form {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 待润色文本长度上限 */
    private static final int TEXT_MAX_LENGTH = 4000;

    /** 目标语言长度上限 */
    private static final int TARGET_LANGUAGE_MAX_LENGTH = 32;

    /** 最大长度限制的下限 */
    private static final int MAX_LENGTH_MIN = 1;

    /** 最大长度限制的上限 */
    private static final int MAX_LENGTH_MAX = 20000;

    /** 支持的润色风格 */
    private static final Set<String> STYLES = Set.of("professional", "casual", "marketing", "concise");

    /** 待润色的原始文本，必填，最多 4000 字 */
    private String originalText;

    /** 润色风格，可选，取 professional / casual / marketing / concise */
    private String style;

    /** 目标语言，可选，缺省中文 */
    private String targetLanguage;

    /** 最大长度限制，可选，1-20000 字 */
    private Integer maxLength;

    @Override
    public void validate() {
        if (originalText == null || originalText.isBlank()) {
            throw new ValidateException(I18N.msg(AiI18nKey.AI_ORIGINAL_TEXT_REQUIRED));
        }
        if (originalText.length() > TEXT_MAX_LENGTH) {
            throw new ValidateException(I18N.msg(AiI18nKey.AI_ORIGINAL_TEXT_TOO_LONG,
                    new Object[] { String.valueOf(TEXT_MAX_LENGTH) }));
        }
        if (style != null && !STYLES.contains(style)) {
            throw new ValidateException(I18N.msg(AiI18nKey.AI_STYLE_INVALID));
        }
        if (targetLanguage != null && targetLanguage.length() > TARGET_LANGUAGE_MAX_LENGTH) {
            throw new ValidateException(I18N.msg(AiI18nKey.AI_TARGET_LANGUAGE_TOO_LONG,
                    new Object[] { String.valueOf(TARGET_LANGUAGE_MAX_LENGTH) }));
        }
        if (maxLength != null && (maxLength < MAX_LENGTH_MIN || maxLength > MAX_LENGTH_MAX)) {
            throw new ValidateException(I18N.msg(AiI18nKey.AI_MAX_LENGTH_INVALID,
                    new Object[] { String.valueOf(MAX_LENGTH_MIN), String.valueOf(MAX_LENGTH_MAX) }));
        }
    }
}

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
 * AI 文本生成请求
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@CheckForm(label = "AI 文本生成")
public class AiGenerateRequest implements Form {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 提示词长度上限 */
    private static final int PROMPT_MAX_LENGTH = 4000;

    /** 支持的生成档位 */
    private static final Set<String> LENGTHS = Set.of("short", "medium", "long");

    /** 生成主题长度上限：主题会拼进提示词，不设限等于绕过提示词的 4000 字上限 */
    private static final int TOPIC_MAX_LENGTH = 200;

    /** 最大 Token 数下限 */
    private static final int MAX_TOKENS_MIN = 1;

    /** 最大 Token 数上限 */
    private static final int MAX_TOKENS_MAX = 8192;

    /** 生成提示词，必填，最多 4000 字 */
    private String prompt;

    /** 生成主题，可选 */
    private String topic;

    /** 生成长度，可选，取 short / medium / long，缺省 medium */
    private String length;

    /** 创造性程度，可选，0-1，缺省 0.7 */
    private Double temperature;

    /** 最大 Token 数，可选，1-8192 */
    private Integer maxTokens;

    @Override
    public void validate() {
        if (prompt == null || prompt.isBlank()) {
            throw new ValidateException(I18N.msg(AiI18nKey.AI_PROMPT_REQUIRED));
        }
        if (prompt.length() > PROMPT_MAX_LENGTH) {
            throw new ValidateException(I18N.msg(AiI18nKey.AI_PROMPT_TOO_LONG,
                    new Object[] { String.valueOf(PROMPT_MAX_LENGTH) }));
        }
        if (length != null && !LENGTHS.contains(length)) {
            throw new ValidateException(I18N.msg(AiI18nKey.AI_LENGTH_INVALID));
        }
        if (topic != null && topic.length() > TOPIC_MAX_LENGTH) {
            throw new ValidateException(I18N.msg(AiI18nKey.AI_TOPIC_TOO_LONG,
                    new Object[] { String.valueOf(TOPIC_MAX_LENGTH) }));
        }
        if (temperature != null && (temperature < 0 || temperature > 1)) {
            throw new ValidateException(I18N.msg(AiI18nKey.AI_TEMPERATURE_INVALID));
        }
        if (maxTokens != null && (maxTokens < MAX_TOKENS_MIN || maxTokens > MAX_TOKENS_MAX)) {
            throw new ValidateException(I18N.msg(AiI18nKey.AI_MAX_TOKENS_INVALID,
                    new Object[] { String.valueOf(MAX_TOKENS_MIN), String.valueOf(MAX_TOKENS_MAX) }));
        }
    }
}

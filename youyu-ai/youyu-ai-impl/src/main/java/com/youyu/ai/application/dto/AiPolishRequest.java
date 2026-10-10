package com.youyu.ai.application.dto;

import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

/**
 * AI 文本润色请求
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Data
@CheckForm(label = "AI文本润色")
public class AiPolishRequest implements Form {

    private String originalText;
    private String style;
    private String targetLanguage;
    private Integer maxLength;

    @Override
    public void validate() {
        I18N.assertTrue(originalText != null && !originalText.isBlank(), "待润色文本不能为空");
    }
}
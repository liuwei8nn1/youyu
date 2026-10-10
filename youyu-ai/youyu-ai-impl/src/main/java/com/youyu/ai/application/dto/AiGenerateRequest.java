package com.youyu.ai.application.dto;

import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

import java.math.BigDecimal;

/**
 * AI 文本生成请求
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Data
@CheckForm(label = "AI文本生成")
public class AiGenerateRequest implements Form {

    private String prompt;
    private String topic;
    private String length;
    private BigDecimal temperature;
    private Integer maxTokens;

    @Override
    public void validate() {
        I18N.assertTrue(prompt != null && !prompt.isBlank(), "生成提示词不能为空");
        if (temperature != null) {
            I18N.assertTrue(temperature.compareTo(BigDecimal.ZERO) >= 0
                    && temperature.compareTo(BigDecimal.valueOf(2)) <= 0,
                    "temperature 必须在 0-2 之间");
        }
    }
}
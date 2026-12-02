package com.youyu.ai.domain.command;

import lombok.Getter;

/**
 * 文本润色指令（领域参数对象）
 */
@Getter
public class TextPolishCommand {

    /** 待润色的原始文本 */
    private final String originalText;

    /** 润色风格 */
    private final String style;

    /** 目标语言 */
    private final String targetLanguage;

    /** 最大长度限制 */
    private final Integer maxLength;

    private TextPolishCommand(String originalText, String style, String targetLanguage, Integer maxLength) {
        this.originalText = originalText;
        this.style = style;
        this.targetLanguage = targetLanguage;
        this.maxLength = maxLength;
    }

    public static TextPolishCommand create(String originalText, String style, String targetLanguage, Integer maxLength) {
        return new TextPolishCommand(originalText, style, targetLanguage, maxLength);
    }
}

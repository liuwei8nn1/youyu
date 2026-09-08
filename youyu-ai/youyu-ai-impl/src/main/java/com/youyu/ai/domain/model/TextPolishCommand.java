package com.youyu.ai.domain.model;

import lombok.Getter;

/**
 * 文本润色指令（领域值对象）
 *
 * @author YouYu Team
 * @since 2026/09/08
 */
@Getter
public class TextPolishCommand {

    /** 待润色的原始文本 */
    private final String originalText;

    /** 润色风格：professional / casual / marketing / concise */
    private final String style;

    /** 目标语言（默认中文） */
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

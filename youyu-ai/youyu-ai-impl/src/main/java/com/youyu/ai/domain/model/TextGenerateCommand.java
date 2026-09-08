package com.youyu.ai.domain.model;

import lombok.Getter;

/**
 * 文本生成指令（领域值对象）
 *
 * @author YouYu Team
 * @since 2026/09/08
 */
@Getter
public class TextGenerateCommand {

    /** 生成提示词 */
    private final String prompt;

    /** 生成主题 */
    private final String topic;

    /** 生成长度：short / medium / long */
    private final String length;

    /** 创造性程度（0-1） */
    private final Double temperature;

    /** 最大 Token 数 */
    private final Integer maxTokens;

    private TextGenerateCommand(String prompt, String topic, String length, Double temperature, Integer maxTokens) {
        this.prompt = prompt;
        this.topic = topic;
        this.length = length;
        this.temperature = temperature;
        this.maxTokens = maxTokens;
    }

    public static TextGenerateCommand create(String prompt, String topic, String length, Double temperature, Integer maxTokens) {
        return new TextGenerateCommand(prompt, topic, length, temperature, maxTokens);
    }
}

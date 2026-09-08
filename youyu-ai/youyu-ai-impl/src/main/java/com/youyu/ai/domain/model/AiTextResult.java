package com.youyu.ai.domain.model;

import lombok.Getter;

/**
 * AI 文本处理结果（领域模型）
 *
 * @author YouYu Team
 * @since 2026/09/08
 */
@Getter
public class AiTextResult {

    /** 处理后的文本内容 */
    private final String content;

    /** 使用的模型名称 */
    private final String modelName;

    /** 消耗的 Token 数量 */
    private final Integer tokensUsed;

    /** 处理耗时（毫秒） */
    private final Long processingTimeMs;

    private AiTextResult(String content, String modelName, Integer tokensUsed, Long processingTimeMs) {
        this.content = content;
        this.modelName = modelName;
        this.tokensUsed = tokensUsed;
        this.processingTimeMs = processingTimeMs;
    }

    public static AiTextResult create(String content, String modelName, Integer tokensUsed, Long processingTimeMs) {
        return new AiTextResult(content, modelName, tokensUsed, processingTimeMs);
    }
}

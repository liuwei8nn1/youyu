package com.youyu.ai.api.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;

/**
 * AI 文本生成响应
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AiGenerateResponse implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 生成的文本 */
    private String generatedText;

    /** 使用的模型名称 */
    private String modelName;

    /** 消耗的 Token 数量 */
    private Integer tokensUsed;

    /** 处理耗时（毫秒） */
    private Long processingTimeMs;

    public static AiGenerateResponse of(String generatedText, String modelName, Integer tokensUsed,
                                        Long processingTimeMs) {
        return new AiGenerateResponse(generatedText, modelName, tokensUsed, processingTimeMs);
    }
}

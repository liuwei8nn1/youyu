package com.youyu.ai.interfaces.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * AI 生成结果视图对象
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiGenerateVO {

    private String generatedText;
    private String modelName;
    private Long tokensUsed;
    private Long processingTimeMs;
}
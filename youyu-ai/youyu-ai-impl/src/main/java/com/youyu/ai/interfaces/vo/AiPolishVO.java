package com.youyu.ai.interfaces.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * AI 润色结果视图对象
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiPolishVO {

    private String polishedText;
    private String modelName;
    private Long tokensUsed;
    private Long processingTimeMs;
}
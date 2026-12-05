package com.youyu.ai.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;

/**
 * AI 文本生成响应 DTO
 *
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "AI 文本生成响应 DTO")
public class AiGenerateResponse implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 生成的文本 */
    @Schema(description = "生成的文本")
    private String generatedText;

    /** 使用的模型名称 */
    @Schema(description = "使用的模型名称")
    private String modelName;

    /** 消耗的 Token 数量 */
    @Schema(description = "消耗的 Token 数量")
    private Integer tokensUsed;

    /** 处理耗时（毫秒） */
    @Schema(description = "处理耗时（毫秒）")
    private Long processingTimeMs;
}

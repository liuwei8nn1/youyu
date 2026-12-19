package com.youyu.ai.interfaces.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * AI 模型配置视图（管理端）。
 */
@Data
public class AiModelVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    private String modelType;
    private String providerCode;
    private String modelCode;
    private String displayName;
    private Integer enabled;
    private Integer contextWindowTokens;
    private Integer contextMessages;
    private Integer summaryEnabled;
    private Integer summaryTriggerTokens;
    private Integer summaryKeepMessages;
    private Integer summaryCharsPerToken;
    private Integer embeddingDimension;
    private Integer embeddingPricePer1k;
    private String remark;
    private Long configVersion;
}
package com.youyu.ai.application.dto;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 可选模型项（应用层输出）：由应用服务筛选可用模型后提供给接口层转换 VO。
 */
@Data
public class ModelOption implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    private String providerCode;
    private String modelCode;
    private String displayName;
    private Integer contextWindowTokens;
}
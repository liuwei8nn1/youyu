package com.youyu.ai.interfaces.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 厂商预置模型（新增厂商时可勾选批量创建）。
 */
@Data
public class VendorPresetModelVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 模型编码（API 实际模型名） */
    private String modelCode;

    /** 推荐展示名 */
    private String displayName;

    /** 上下文窗口（token） */
    private Integer contextWindowTokens;

    /** 输入单价（分/千 token） */
    private Integer inputPricePer1k;

    /** 输出单价（分/千 token） */
    private Integer outputPricePer1k;
}

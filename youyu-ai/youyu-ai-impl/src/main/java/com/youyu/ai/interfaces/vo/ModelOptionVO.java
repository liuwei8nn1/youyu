package com.youyu.ai.interfaces.vo;

import com.youyu.ai.application.dto.ModelOption;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * H5 可选模型项（bootstrap 下发）。
 */
@Data
public class ModelOptionVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 模型配置 ID */
    private Long id;

    /** 所属提供商编码 */
    private String providerCode;

    /** API 实际模型编码 */
    private String modelCode;

    /** 展示名 */
    private String displayName;

    /** 上下文窗口（token），便于前端展示/提示 */
    private Integer contextWindowTokens;

    public static ModelOptionVO of(ModelOption option) {
        ModelOptionVO vo = new ModelOptionVO();
        vo.setId(option.getId());
        vo.setProviderCode(option.getProviderCode());
        vo.setModelCode(option.getModelCode());
        vo.setDisplayName(option.getDisplayName());
        vo.setContextWindowTokens(option.getContextWindowTokens());
        return vo;
    }
}
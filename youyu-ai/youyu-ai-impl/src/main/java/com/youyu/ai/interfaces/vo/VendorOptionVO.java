package com.youyu.ai.interfaces.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 厂商下拉选项（管理端新增提供商时使用）。
 */
@Data
public class VendorOptionVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 厂商标识（落库值） */
    private String code;

    /** 展示名 */
    private String displayName;

    /** 默认接口地址；为空表示需要手填 */
    private String defaultBaseUrl;

    /** 是否允许自定义接口地址 */
    private Boolean customBaseUrl;
}

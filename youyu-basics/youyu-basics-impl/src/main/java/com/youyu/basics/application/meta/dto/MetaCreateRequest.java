package com.youyu.basics.application.meta.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 新建 meta 配置入参。
 * <p>
 * 商户员工强制写入本商户，{@code merchantId} 会被忽略；平台员工可以指定目标商户
 * （0=平台级，不传默认 0），用于代管商户配置。
 */
@Data
public class MetaCreateRequest {

    /**
     * 目标商户ID（仅平台员工有效；0=平台级）。
     * 商户员工忽略此值，避免把配置写到别的商户名下。
     */
    private Long merchantId;

    /** 配置类型（MetaType.value） */
    private Integer metaType;

    /** 配置名称 */
    private String name;

    /** 配置值（JSON 原文） */
    private String value;

    /** 状态：0-禁用 1-启用（不传默认启用） */
    @Schema(allowableValues = {"0", "1"})
    private Integer status;
}

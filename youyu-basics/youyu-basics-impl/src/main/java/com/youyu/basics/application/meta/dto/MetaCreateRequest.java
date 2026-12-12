package com.youyu.basics.application.meta.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 新建 meta 配置入参。
 * <p>
 * 归属取当前商户边界，<b>不接受请求体指定商户号</b>：商户员工写本商户，平台员工写平台自营（{@code 0}）。
 */
@Data
public class MetaCreateRequest {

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

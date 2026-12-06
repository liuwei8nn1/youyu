package com.youyu.basics.application.meta.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 修改 meta 配置入参。
 * <p>
 * 类型与商户归属不可改：要换类型请删除后重建（白名单封闭，避免同一条记录被改成另一种语义）。
 */
@Data
public class MetaUpdateRequest {

    /** 配置ID */
    private Long id;

    /** 配置名称 */
    private String name;

    /** 配置值（JSON 原文） */
    private String value;

    /** 状态：0-禁用 1-启用 */
    @Schema(allowableValues = {"0", "1"})
    private Integer status;
}

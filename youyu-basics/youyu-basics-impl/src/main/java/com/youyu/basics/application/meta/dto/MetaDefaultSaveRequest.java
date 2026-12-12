package com.youyu.basics.application.meta.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 保存平台默认配置（{@code merchant_id = -1}）入参。
 * <p>
 * 按类型 upsert：一种类型只有一行默认值，不存在「新建多个默认」。
 */
@Data
public class MetaDefaultSaveRequest {

    /** 配置类型（MetaType.value，白名单封闭） */
    private Integer metaType;

    /** 配置名称（可空，默认取类型名） */
    private String name;

    /** 配置值（必须是该类型对应的 JSON 原文） */
    private String value;

    /** 状态：0-禁用 1-启用（可空，默认启用） */
    @Schema(allowableValues = {"0", "1"})
    private Integer status;
}

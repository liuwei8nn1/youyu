package com.youyu.basics.application.meta.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * meta 配置管理端分页查询入参。
 */
@Data
public class MetaPageRequest {

    /** 所属领域（MetaDomain.value，可空；空=全部领域） */
    private String domain;

    /** 商户ID（仅平台员工可按商户筛选，可空） */
    private Long merchantId;

    /** 配置类型（MetaType.value，可空） */
    private Integer metaType;

    /** 名称关键字（模糊，可空） */
    private String name;

    /** 状态：0-禁用 1-启用（可空） */
    @Schema(allowableValues = {"0", "1"})
    private Integer status;
}

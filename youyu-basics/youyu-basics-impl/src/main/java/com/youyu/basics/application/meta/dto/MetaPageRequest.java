package com.youyu.basics.application.meta.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * meta 配置管理端分页查询入参（「本商户」那一层）。
 * <p>
 * <b>没有商户号参数</b>：查谁的数据由登录身份决定（商户员工=本商户、平台员工=平台自营 {@code 0}），
 * 服务端不接受请求体指定商户。
 */
@Data
public class MetaPageRequest {

    /** 所属领域（MetaDomain.value，可空；空=全部领域） */
    private String domain;

    /** 配置类型（MetaType.value，可空） */
    private Integer metaType;

    /** 名称关键字（模糊，可空） */
    private String name;

    /** 状态：0-禁用 1-启用（可空） */
    @Schema(allowableValues = {"0", "1"})
    private Integer status;
}

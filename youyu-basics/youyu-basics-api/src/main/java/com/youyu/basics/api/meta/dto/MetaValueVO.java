package com.youyu.basics.api.meta.dto;

import lombok.Data;

/**
 * meta 配置值（服务端 → SDK）。
 * <p>
 * {@link #value} 是 JSON 原文而不是已解析对象：契约层不依赖具体业务类型，
 * SDK 按 {@code MetaType.getValueType()} 自行反序列化。
 */
@Data
public class MetaValueVO {

    /** 所属领域（共享表分区） */
    private String domain;

    /**
     * 这条值来自哪个作用域：{@code -1} = 平台默认（即当前商户没自配，是继承来的）、
     * {@code 0} = 平台自营、{@code >0} = 该商户自己配置的。
     */
    private Long merchantId;

    /** 配置类型（MetaType.value） */
    private Integer metaType;

    /** 配置名称 */
    private String name;

    /** 配置值（JSON 原文） */
    private String value;

    /** 状态：0-禁用 1-启用 */
    private Integer status;
}

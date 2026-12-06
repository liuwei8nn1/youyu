package com.youyu.basics.api.meta.dto;

import lombok.Data;

/**
 * meta 配置读取请求（内部接口）。
 * <p>
 * {@code merchantId} 必须显式传：服务间调用没有登录上下文，框架无法替调用方推断商户归属。
 * 平台级配置传 {@code 0}，<b>不会</b>按商户号回落到平台配置。
 */
@Data
public class MetaGetRequest {

    /** 商户ID（0=平台） */
    private Long merchantId;

    /** 配置类型（MetaType.value） */
    private Integer metaType;
}

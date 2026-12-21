package com.youyu.basics.domain.meta.model;

import com.youyu.basics.api.meta.MetaType;

import java.time.LocalDateTime;

/**
 * 通用配置领域模型。
 * <p>
 * 字段与表 {@code yy_meta} 一一对应；配置值保持 JSON 原文，解析责任在应用层 / SDK，
 * 领域模型不关心具体业务类型。
 * <p>
 * {@code merchantId} 只有三种含义：{@link #DEFAULT_MERCHANT_ID}（平台默认，商户没自配时唯一的回落来源）、
 * {@code 0}（平台自营这个商户，和入驻商户一样的一份真实配置）、{@code >0}（入驻商户自己的）。
 * <b>{@code 0} 绝不当别人的默认值</b>：它是直营商户的配置，一旦当兜底，改一次直营配置等于改掉所有商户。
 *
 * @param id         主键
 * @param merchantId 商户ID（-1=平台默认，0=平台自营，>0=入驻商户）
 * @param domain     所属领域（共享表分区，MetaType.domain）
 * @param metaType   配置类型（MetaType.value）
 * @param name       配置名称（展示用）
 * @param value      配置值（JSON 原文）
 * @param status     状态：0-禁用 1-启用
 * @param updateTime 更新时间
 */
public record MetaConfig(
        Long id,
        Long merchantId,
        String domain,
        Integer metaType,
        String name,
        String value,
        Integer status,
        LocalDateTime updateTime
) {

    /** 平台默认配置的商户ID（跨商户兜底；只有 {@code yy_meta} 用这个作用域，不要扩散到其它租户表） */
    public static final long DEFAULT_MERCHANT_ID = MetaType.DEFAULT_MERCHANT_ID;
}

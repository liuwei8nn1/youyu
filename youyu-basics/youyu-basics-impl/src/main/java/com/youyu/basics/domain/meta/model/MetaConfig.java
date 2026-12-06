package com.youyu.basics.domain.meta.model;

import java.time.LocalDateTime;

/**
 * 通用配置领域模型。
 * <p>
 * 字段与表 {@code yy_meta} 一一对应；配置值保持 JSON 原文，解析责任在应用层 / SDK，
 * 领域模型不关心具体业务类型。
 *
 * @param id         主键
 * @param merchantId 商户ID（0=平台）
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
}

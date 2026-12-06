package com.youyu.basics.domain.meta.query;

/**
 * meta 配置管理端分页查询条件。
 * <p>
 * {@code merchantId} 仅对平台员工有意义（可按商户筛选）；商户员工的可见范围由仓储层
 * 强制追加 {@code merchant_id = 当前商户}，传其他商户号只会查不到数据（fail closed）。
 *
 * @param domain     所属领域（共享表分区，取 MetaType.domain）
 * @param merchantId 商户ID（可空）
 * @param metaType   配置类型（MetaType.value，可空）
 * @param name       名称关键字（模糊，可空）
 * @param status     状态（可空）
 */
public record MetaPageQuery(String domain, Long merchantId, Integer metaType, String name, Integer status) {
}

package com.youyu.basics.domain.meta.query;

/**
 * meta 配置管理端分页查询条件。
 * <p>
 * 不含商户号：可见范围恒等于当前登录身份（商户员工=本商户、平台员工=平台自营 {@code 0}），
 * 由仓储层交给租户插件追加 {@code merchant_id} 条件。想「按商户看别人的配置」是另一套入口，
 * 不该在查询条件里带商户号——那只会和边界条件相与，选出空集。
 *
 * @param domain   所属领域（共享表分区，取 MetaType.domain）
 * @param metaType 配置类型（MetaType.value，可空）
 * @param name     名称关键字（模糊，可空）
 * @param status   状态（可空）
 */
public record MetaPageQuery(String domain, Integer metaType, String name, Integer status) {
}

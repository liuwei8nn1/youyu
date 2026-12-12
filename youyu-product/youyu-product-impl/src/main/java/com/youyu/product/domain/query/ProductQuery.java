package com.youyu.product.domain.query;

/**
 * 商品列表查询条件（领域层）。
 * <p>
 * 商户边界不在这里：由租户插件按当前商户边界追加 {@code merchant_id}。
 * 要看某个商户的商品走总台入口 {@code /product/platformList}（入参商户号 + 声明作用域），
 * 要看全部才显式 {@code runWithoutTenantScope}——
 * 查询条件里再带一个商户号只会和边界条件相与。
 *
 * @param productName 商品名称（模糊）
 * @param status      商品状态：1-上架 0-下架
 */
public record ProductQuery(String productName, Integer status) {
}

package com.youyu.product.domain.query;

/**
 * 商品列表查询条件（领域层）。
 * <p>
 * 商户边界不在这里：由仓储基类按当前登录身份追加 {@code merchant_id}，
 * 平台员工看到全量，商户员工只看到本商户。
 *
 * @param productName 商品名称（模糊）
 * @param status      商品状态：1-上架 0-下架
 * @param merchantId  商户筛选（仅平台身份生效，商户身份由仓储基类强制）
 */
public record ProductQuery(String productName, Integer status, Long merchantId) {
}

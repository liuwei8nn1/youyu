package com.youyu.order.domain.query;

import java.time.LocalDateTime;

/**
 * 订单列表查询条件（领域层）。
 * <p>
 * 商户边界不在这里：由租户插件按当前商户边界追加 {@code merchant_id}。
 * 要看某个商户的订单走总台入口 {@code /orders/platformList}（入参商户号 + 声明作用域），
 * 要看全部才显式 {@code runWithoutTenantScope}——
 * 查询条件里再带一个商户号只会和边界条件相与。
 *
 * @param orderNo    订单号（精确）
 * @param status     订单状态
 * @param orderType  订单类型：NORMAL / SECKILL
 * @param startTime  创建时间起（含）
 * @param endTime    创建时间止（含）
 */
public record OrderQuery(String orderNo, Integer status, String orderType,
                         LocalDateTime startTime, LocalDateTime endTime) {
}

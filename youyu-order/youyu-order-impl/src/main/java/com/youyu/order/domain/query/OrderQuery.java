package com.youyu.order.domain.query;

import java.time.LocalDateTime;

/**
 * 订单列表查询条件（领域层）。
 * <p>
 * 商户边界不在这里：由仓储基类按当前登录身份追加 {@code merchant_id}，
 * 平台员工看到全量，商户员工只看到本商户。
 *
 * @param orderNo    订单号（精确）
 * @param status     订单状态
 * @param orderType  订单类型：NORMAL / SECKILL
 * @param startTime  创建时间起（含）
 * @param endTime    创建时间止（含）
 * @param merchantId 商户筛选（仅平台身份生效，商户身份由仓储基类强制）
 */
public record OrderQuery(String orderNo, Integer status, String orderType,
                         LocalDateTime startTime, LocalDateTime endTime,
                         Long merchantId) {
}

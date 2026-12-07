package com.youyu.order.domain.model;

import java.time.LocalDateTime;

/**
 * 支付结果（领域层）
 * <p>
 * 支付成功与「业务上模拟失败」都通过本对象表达，失败时不改订单状态。
 *
 * @param success       是否支付成功
 * @param payChannel    支付渠道
 * @param payNo         支付流水号（成功时非空）
 * @param payTime       支付时间（成功时非空）
 * @param failureReason 失败原因（失败时非空）
 */
public record PayResult(boolean success, String payChannel, String payNo,
                        LocalDateTime payTime, String failureReason) {

    public static PayResult success(String payChannel, String payNo, LocalDateTime payTime) {
        return new PayResult(true, payChannel, payNo, payTime, null);
    }

    public static PayResult failure(String payChannel, String failureReason) {
        return new PayResult(false, payChannel, null, null, failureReason);
    }
}

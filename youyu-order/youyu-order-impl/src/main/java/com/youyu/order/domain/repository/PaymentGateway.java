package com.youyu.order.domain.repository;

import com.youyu.order.domain.model.Order;
import com.youyu.order.domain.model.PayResult;

/**
 * 支付端口（领域层）
 * <p>
 * 只表达「对一笔待支付订单发起支付」这一动作，不关心具体渠道实现。
 * 当前仅提供 Mock 实现用于演示，不接真实支付渠道。
 */
public interface PaymentGateway {

    /**
     * 对订单发起支付
     *
     * @param order 待支付订单
     * @return 支付结果（成功或业务失败）
     */
    PayResult pay(Order order);
}

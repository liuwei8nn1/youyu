package com.youyu.order.infrastructure.external.payment;

import com.youyu.common.i18n.I18N;
import com.youyu.order.api.constant.OrderI18nKey;
import com.youyu.order.domain.model.Order;
import com.youyu.order.domain.model.PayResult;
import com.youyu.order.domain.repository.PaymentGateway;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 模拟支付实现
 * <p>
 * 规则：订单号最后一位（校验位）为奇数则支付成功，偶数则支付失败。
 * 连续下单时校验位奇偶交替，便于同时演示「支付成功」与「未支付超时取消」两条路径。
 * <p>
 * 规则写死在本类，不读配置；要反转结果只改这里一行。
 */
@Slf4j
@Component
public class MockPaymentGateway implements PaymentGateway {

    /** 支付渠道标识 */
    public static final String CHANNEL = "MOCK";

    @Override
    public PayResult pay(Order order) {
        String orderNo = order.getOrderNo();
        int lastDigit = orderNo.charAt(orderNo.length() - 1) - '0';
        boolean success = lastDigit % 2 == 1;

        log.info("[MOCK] orderNo={}, lastDigit={}, result={}",
                orderNo, lastDigit, success ? "SUCCESS" : "FAIL");

        if (!success) {
            return PayResult.failure(CHANNEL, I18N.msg(OrderI18nKey.ORDER_PAY_MOCK_FAILED));
        }
        LocalDateTime payTime = LocalDateTime.now();
        String payNo = CHANNEL + System.currentTimeMillis()
                + String.format("%04d", ThreadLocalRandom.current().nextInt(10000));
        return PayResult.success(CHANNEL, payNo, payTime);
    }
}

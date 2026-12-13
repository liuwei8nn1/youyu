package com.youyu.order.infrastructure.external.payment;

import com.youyu.common.i18n.I18N;
import com.youyu.order.api.constant.OrderI18nKey;
import com.youyu.order.domain.model.Order;
import com.youyu.order.domain.model.PayResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Mock 支付规则：订单号尾数奇数成功、偶数失败。
 * <p>
 * 这条规则是 C 端演示「支付成功」与「未支付超时取消」两条路径的唯一开关，
 * 写错了整条演示链路只剩一条分支。
 */
class MockPaymentGatewayTest {

    private final MockPaymentGateway gateway = new MockPaymentGateway();

    @BeforeEach
    void initI18n() {
        I18N.messageSource = new StaticMessageSource();
        I18N.localeSupplier = () -> Locale.SIMPLIFIED_CHINESE;
    }

    @AfterEach
    void clearI18n() {
        I18N.messageSource = null;
        I18N.localeSupplier = null;
    }

    @Test
    @DisplayName("订单号尾数为奇数时支付成功，返回渠道、流水号与支付时间")
    void oddLastDigitPaysSuccessfully() {
        PayResult result = gateway.pay(orderWithNo("20261208001"));

        assertTrue(result.success());
        assertEquals(MockPaymentGateway.CHANNEL, result.payChannel());
        assertNotNull(result.payNo());
        assertTrue(result.payNo().startsWith(MockPaymentGateway.CHANNEL));
        assertNotNull(result.payTime());
        assertNull(result.failureReason());
    }

    @Test
    @DisplayName("订单号尾数为偶数时支付失败，不改任何支付字段")
    void evenLastDigitFails() {
        PayResult result = gateway.pay(orderWithNo("20261208002"));

        assertFalse(result.success());
        assertEquals(OrderI18nKey.ORDER_PAY_MOCK_FAILED, result.failureReason());
        assertNull(result.payNo());
        assertNull(result.payTime());
    }

    @Test
    @DisplayName("尾数 0 视为偶数失败，尾数 9 视为奇数成功")
    void boundaryDigitsFollowParityRule() {
        assertFalse(gateway.pay(orderWithNo("20261208010")).success());
        assertTrue(gateway.pay(orderWithNo("20261208009")).success());
    }

    private static Order orderWithNo(String orderNo) {
        Order order = Order.createNormalOrder(1001L, 5001L, "测试商品", 2001L, 1,
                new BigDecimal("10.00"), null);
        order.initialize(9001L, orderNo, LocalDateTime.now().plusMinutes(30));
        return order;
    }
}

package com.youyu.order.domain.model;

import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.i18n.I18N;
import com.youyu.order.api.constant.OrderI18nKey;
import com.youyu.order.domain.command.SeckillOrderCreateCmd;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import com.youyu.common.exception.ClientFaultException;

/**
 * 订单聚合根的状态机与建单规则。
 * <p>
 * 纯 POJO 测试，不加载 Spring；{@code I18N} 用 {@link StaticMessageSource} 兜底
 * （找不到 key 时 {@code I18N.msg} 返回 key 本身，断言直接比对 key 常量）。
 */
class OrderTest {

    private static final Long USER_ID = 1001L;
    private static final Long PRODUCT_ID = 5001L;
    private static final Long MERCHANT_ID = 2001L;
    private static final Long ACTIVITY_ID = 3001L;
    private static final BigDecimal PRICE = new BigDecimal("10.00");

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

    @Nested
    @DisplayName("建单")
    class Create {

        @Test
        @DisplayName("普通订单：金额=单价×数量，初始为待支付")
        void normalOrderCalculatesAmountAndStartsPending() {
            ShippingAddress address = address();

            Order order = Order.createNormalOrder(USER_ID, PRODUCT_ID, "测试商品", MERCHANT_ID, 3, PRICE, address);

            assertEquals(Order.ORDER_TYPE_NORMAL, order.getOrderType());
            assertEquals(Order.STATUS_PENDING, order.getStatus());
            assertEquals(new BigDecimal("30.00"), order.getAmount());
            assertEquals(PRICE, order.getProductPrice());
            assertEquals("测试商品", order.getProductName());
            assertEquals(MERCHANT_ID, order.getMerchantId());
            assertSame(address, order.getShippingAddress());
        }

        @Test
        @DisplayName("秒杀订单：命令字段原样落到聚合根，初始为待支付")
        void seckillOrderCopiesCommandFields() {
            Order order = Order.createSeckillOrder(seckillCmd(ACTIVITY_ID));

            assertEquals(Order.ORDER_TYPE_SECKILL, order.getOrderType());
            assertEquals(Order.STATUS_PENDING, order.getStatus());
            assertEquals(ACTIVITY_ID, order.getActivityId());
            assertEquals(new BigDecimal("19.90"), order.getAmount());
            assertTrue(order.isSeckillOrder());
        }

        @Test
        @DisplayName("初始化写入订单号、ID 与支付过期时间")
        void initializeSetsIdentityAndExpireTime() {
            Order order = Order.createNormalOrder(USER_ID, PRODUCT_ID, "测试商品", MERCHANT_ID, 1, PRICE, null);
            LocalDateTime expireTime = LocalDateTime.now().plusMinutes(30);

            order.initialize(9001L, "20261208001", expireTime);

            assertEquals(9001L, order.getId());
            assertEquals("20261208001", order.getOrderNo());
            assertEquals(expireTime, order.getPayExpireTime());
        }
    }

    @Nested
    @DisplayName("校验")
    class Validate {

        @Test
        @DisplayName("合法普通订单通过校验")
        void validNormalOrderPasses() {
            restored(USER_ID, PRODUCT_ID, 1, PRICE, Order.ORDER_TYPE_NORMAL, null).validate();
        }

        @Test
        @DisplayName("用户ID为空或非正数被拒")
        void invalidUserIdRejected() {
            assertThrows(ClientFaultException.class,
                    () -> restored(0L, PRODUCT_ID, 1, PRICE, Order.ORDER_TYPE_NORMAL, null).validate());
            assertThrows(ClientFaultException.class,
                    () -> restored(null, PRODUCT_ID, 1, PRICE, Order.ORDER_TYPE_NORMAL, null).validate());
        }

        @Test
        @DisplayName("商品ID为空或非正数被拒")
        void invalidProductIdRejected() {
            assertThrows(ClientFaultException.class,
                    () -> restored(USER_ID, 0L, 1, PRICE, Order.ORDER_TYPE_NORMAL, null).validate());
        }

        @Test
        @DisplayName("购买数量必须大于 0")
        void nonPositiveQuantityRejected() {
            ClientFaultException e = assertThrows(ClientFaultException.class,
                    () -> restored(USER_ID, PRODUCT_ID, 0, PRICE, Order.ORDER_TYPE_NORMAL, null).validate());
            assertEquals(OrderI18nKey.ORDER_QUANTITY_POSITIVE, e.getMessage());
        }

        @Test
        @DisplayName("订单金额必须大于 0")
        void nonPositiveAmountRejected() {
            ClientFaultException e = assertThrows(ClientFaultException.class,
                    () -> restored(USER_ID, PRODUCT_ID, 1, BigDecimal.ZERO, Order.ORDER_TYPE_NORMAL, null).validate());
            assertEquals(OrderI18nKey.ORDER_AMOUNT_POSITIVE, e.getMessage());
        }

        @Test
        @DisplayName("未知订单类型被拒")
        void unknownOrderTypeRejected() {
            ClientFaultException e = assertThrows(ClientFaultException.class,
                    () -> restored(USER_ID, PRODUCT_ID, 1, PRICE, "UNKNOWN", null).validate());
            assertEquals(OrderI18nKey.ORDER_TYPE_INVALID, e.getMessage());
        }

        @Test
        @DisplayName("秒杀订单缺活动ID被拒")
        void seckillOrderWithoutActivityRejected() {
            ClientFaultException e = assertThrows(ClientFaultException.class,
                    () -> restored(USER_ID, PRODUCT_ID, 1, PRICE, Order.ORDER_TYPE_SECKILL, null).validate());
            assertEquals(OrderI18nKey.ORDER_SECKILL_ACTIVITY_REQUIRED, e.getMessage());
        }

        @Test
        @DisplayName("秒杀订单带活动ID通过校验")
        void seckillOrderWithActivityPasses() {
            restored(USER_ID, PRODUCT_ID, 1, PRICE, Order.ORDER_TYPE_SECKILL, ACTIVITY_ID).validate();
        }
    }

    @Nested
    @DisplayName("状态流转")
    class StatusTransition {

        @Test
        @DisplayName("待支付订单可取消")
        void pendingOrderCanBeCancelled() {
            Order order = restored(USER_ID, PRODUCT_ID, 1, PRICE, Order.ORDER_TYPE_NORMAL, null);

            order.cancel();

            assertEquals(Order.STATUS_CANCELLED, order.getStatus());
        }

        @Test
        @DisplayName("已支付订单不可取消")
        void paidOrderCannotBeCancelled() {
            Order order = restored(USER_ID, PRODUCT_ID, 1, PRICE, Order.ORDER_TYPE_NORMAL, null);
            order.markAsPaid("MOCK", "PAY001", LocalDateTime.now());

            BusinessFaultException e = assertThrows(BusinessFaultException.class, order::cancel);
            assertEquals(OrderI18nKey.ORDER_CANCEL_PENDING_ONLY, e.getMessage());
        }

        @Test
        @DisplayName("待支付订单标记支付后写入渠道、流水号与支付时间")
        void pendingOrderCanBeMarkedPaid() {
            Order order = restored(USER_ID, PRODUCT_ID, 1, PRICE, Order.ORDER_TYPE_NORMAL, null);
            LocalDateTime payTime = LocalDateTime.of(2026, 12, 8, 10, 0);

            order.markAsPaid("MOCK", "PAY001", payTime);

            assertEquals(Order.STATUS_PAID, order.getStatus());
            assertTrue(order.isPaid());
            assertEquals("MOCK", order.getPayChannel());
            assertEquals("PAY001", order.getPayNo());
            assertEquals(payTime, order.getPayTime());
        }

        @Test
        @DisplayName("订单不能重复标记支付")
        void paidOrderCannotBeMarkedPaidAgain() {
            Order order = restored(USER_ID, PRODUCT_ID, 1, PRICE, Order.ORDER_TYPE_NORMAL, null);
            order.markAsPaid("MOCK", "PAY001", LocalDateTime.now());

            BusinessFaultException e = assertThrows(BusinessFaultException.class,
                    () -> order.markAsPaid("MOCK", "PAY002", LocalDateTime.now()));
            assertEquals(OrderI18nKey.ORDER_PAY_PENDING_ONLY, e.getMessage());
        }

        @Test
        @DisplayName("待支付订单可标记超时，结果为已取消")
        void pendingOrderCanBeMarkedTimeout() {
            Order order = restored(USER_ID, PRODUCT_ID, 1, PRICE, Order.ORDER_TYPE_NORMAL, null);

            order.markAsTimeout();

            assertEquals(Order.STATUS_CANCELLED, order.getStatus());
        }

        @Test
        @DisplayName("已支付订单不能再标记超时")
        void paidOrderCannotBeMarkedTimeout() {
            Order order = restored(USER_ID, PRODUCT_ID, 1, PRICE, Order.ORDER_TYPE_NORMAL, null);
            order.markAsPaid("MOCK", "PAY001", LocalDateTime.now());

            BusinessFaultException e = assertThrows(BusinessFaultException.class, order::markAsTimeout);
            assertEquals(OrderI18nKey.ORDER_TIMEOUT_PENDING_ONLY, e.getMessage());
        }
    }

    @Nested
    @DisplayName("时间与状态判断")
    class TimeAndState {

        @Test
        @DisplayName("普通订单支付窗口 30 分钟，秒杀订单 5 分钟")
        void payTimeoutMinutesDependOnOrderType() {
            Order normal = restored(USER_ID, PRODUCT_ID, 1, PRICE, Order.ORDER_TYPE_NORMAL, null);
            Order seckill = Order.createSeckillOrder(seckillCmd(ACTIVITY_ID));

            assertEquals(30, normal.getPayTimeoutMinutes());
            assertEquals(5, seckill.getPayTimeoutMinutes());
        }

        @Test
        @DisplayName("无过期时间视为未过期")
        void nullExpireTimeIsNotExpired() {
            Order order = restored(USER_ID, PRODUCT_ID, 1, PRICE, Order.ORDER_TYPE_NORMAL, null);
            assertFalse(order.isExpired());
        }

        @Test
        @DisplayName("过期时间已过 / 未到分别判定")
        void expiredDependsOnExpireTime() {
            Order expired = restoredWithExpire(USER_ID, PRODUCT_ID, 1, PRICE, Order.ORDER_TYPE_NORMAL, null,
                    LocalDateTime.now().minusMinutes(1));
            Order alive = restoredWithExpire(USER_ID, PRODUCT_ID, 1, PRICE, Order.ORDER_TYPE_NORMAL, null,
                    LocalDateTime.now().plusMinutes(1));

            assertTrue(expired.isExpired());
            assertFalse(alive.isExpired());
        }

        @Test
        @DisplayName("只有待支付状态是 isPendingPay")
        void pendingPayOnlyMatchesPendingStatus() {
            Order pending = restored(USER_ID, PRODUCT_ID, 1, PRICE, Order.ORDER_TYPE_NORMAL, null);
            Order paid = restored(USER_ID, PRODUCT_ID, 1, PRICE, Order.ORDER_TYPE_NORMAL, null);
            paid.markAsPaid("MOCK", "PAY001", LocalDateTime.now());

            assertTrue(pending.isPendingPay());
            assertFalse(paid.isPendingPay());
        }
    }

    private static ShippingAddress address() {
        return ShippingAddress.create("张三", "13800138000", "广东省", "深圳市", "南山区", "科技园1号", null);
    }

    private static SeckillOrderCreateCmd seckillCmd(Long activityId) {
        return SeckillOrderCreateCmd.builder()
                .orderId(9001L)
                .userId(USER_ID)
                .productId(PRODUCT_ID)
                .productName("测试商品")
                .productPrice(new BigDecimal("19.90"))
                .merchantId(MERCHANT_ID)
                .quantity(1)
                .amount(new BigDecimal("19.90"))
                .activityId(activityId)
                .shippingAddress(address())
                .build();
    }

    private static Order restored(Long userId, Long productId, Integer quantity, BigDecimal amount,
                                  String orderType, Long activityId) {
        return restoredWithExpire(userId, productId, quantity, amount, orderType, activityId,
                LocalDateTime.now().plusMinutes(30));
    }

    private static Order restoredWithExpire(Long userId, Long productId, Integer quantity, BigDecimal amount,
                                            String orderType, Long activityId, LocalDateTime payExpireTime) {
        return Order.restore(9001L, "20261208001", userId, productId, "测试商品", PRICE, MERCHANT_ID,
                quantity, amount, orderType, activityId, payExpireTime, Order.STATUS_PENDING,
                null, null, null, LocalDateTime.now(), LocalDateTime.now());
    }
}

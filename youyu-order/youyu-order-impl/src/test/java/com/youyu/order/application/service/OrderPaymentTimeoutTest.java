package com.youyu.order.application.service;

import com.youyu.basics.api.operlog.dto.OperLogMessage;
import com.youyu.basics.sdk.operlog.OperLogPublisher;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.i18n.I18N;
import com.youyu.framework.context.MerchantContextHolder;
import com.youyu.order.api.dto.SeckillOrderTimeoutMessage;
import com.youyu.order.api.constant.OrderI18nKey;
import com.youyu.order.domain.model.Order;
import com.youyu.order.domain.model.PayResult;
import com.youyu.order.domain.repository.OrderRepository;
import com.youyu.order.domain.repository.PaymentGateway;
import com.youyu.order.infrastructure.messaging.NormalStockRollbackMessageProducer;
import com.youyu.order.infrastructure.messaging.OrderTimeoutMessageProducer;
import com.youyu.order.infrastructure.messaging.SeckillStockRollbackMessageProducer;
import com.youyu.order.infrastructure.metrics.OrderMetrics;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import com.youyu.order.interfaces.vo.PayResultVO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.context.support.StaticMessageSource;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 支付与超时的条件更新分支。
 * <p>
 * 这两条链路真正的风险在并发：支付与超时关单都能把「待支付」改走，
 * 必须靠仓储的条件更新（影响 0 行 / 1 行）决定谁生效，失败方不得再回补库存。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class OrderPaymentTimeoutTest {

    private static final Long ORDER_ID = 9001L;
    private static final Long USER_ID = 1001L;
    private static final Long MERCHANT_ID = 2001L;
    private static final Long PRODUCT_ID = 5001L;
    private static final Long ACTIVITY_ID = 3001L;
    private static final String ORDER_NO = "20261208001";

    @Mock
    private OrderRepository orderRepository;
    @Mock
    private PaymentGateway paymentGateway;
    @Mock
    private OrderTimeoutMessageProducer orderTimeoutMessageProducer;
    @Mock
    private NormalStockRollbackMessageProducer normalStockRollbackMessageProducer;
    @Mock
    private SeckillStockRollbackMessageProducer seckillStockRollbackMessageProducer;
    @Mock
    private OperLogPublisher operLogPublisher;
    @Mock
    private OrderMetrics orderMetrics;

    @InjectMocks
    private OrderApplicationService service;

    @BeforeEach
    void setUp() {
        I18N.messageSource = new StaticMessageSource();
        I18N.localeSupplier = () -> Locale.SIMPLIFIED_CHINESE;
        // 顾客没有商户归属：可见性查询走显式无边界方法
        MerchantContextHolder.setMerchantId(null);
    }

    @AfterEach
    void tearDown() {
        I18N.messageSource = null;
        I18N.localeSupplier = null;
        MerchantContextHolder.clear();
    }

    @Nested
    @DisplayName("支付")
    class Pay {

        @Test
        @DisplayName("已支付订单幂等返回成功，不再调用支付渠道")
        void paidOrderReturnsIdempotently() {
            givenOrder(order(Order.STATUS_PAID, Order.ORDER_TYPE_NORMAL, null, plusMinutes(30)));

            PayResultVO vo = service.payOrder(ORDER_ID, USER_ID);

            assertTrue(vo.getSuccess());
            assertEquals(Order.STATUS_PAID, vo.getStatus());
            verifyNoInteractions(paymentGateway);
            verify(orderRepository, never()).markPaidIfPending(any(), any(), any(), any());
        }

        @Test
        @DisplayName("已取消订单不能支付")
        void cancelledOrderCannotPay() {
            givenOrder(order(Order.STATUS_CANCELLED, Order.ORDER_TYPE_NORMAL, null, plusMinutes(30)));

            BusinessFaultException e = assertThrows(BusinessFaultException.class, () -> service.payOrder(ORDER_ID, USER_ID));

            assertEquals(OrderI18nKey.ORDER_PAY_CANCELLED, e.getMessage());
            verifyNoInteractions(paymentGateway);
        }

        @Test
        @DisplayName("已过支付窗口不能支付")
        void expiredOrderCannotPay() {
            givenOrder(order(Order.STATUS_PENDING, Order.ORDER_TYPE_NORMAL, null, plusMinutes(-1)));

            BusinessFaultException e = assertThrows(BusinessFaultException.class, () -> service.payOrder(ORDER_ID, USER_ID));

            assertEquals(OrderI18nKey.ORDER_PAY_EXPIRED, e.getMessage());
            verifyNoInteractions(paymentGateway);
        }

        @Test
        @DisplayName("不能支付别人的订单（不存在与无权同一提示）")
        void otherUsersOrderIsNotVisible() {
            givenOrder(order(Order.STATUS_PENDING, Order.ORDER_TYPE_NORMAL, null, plusMinutes(30)));

            BusinessFaultException e = assertThrows(BusinessFaultException.class, () -> service.payOrder(ORDER_ID, 9999L));

            assertEquals(OrderI18nKey.ORDER_NOT_VISIBLE, e.getMessage());
        }

        @Test
        @DisplayName("订单不存在时同样返回不可见")
        void missingOrderIsNotVisible() {
            when(orderRepository.findByIdIgnoreScope(ORDER_ID)).thenReturn(Optional.empty());

            BusinessFaultException e = assertThrows(BusinessFaultException.class, () -> service.payOrder(ORDER_ID, USER_ID));

            assertEquals(OrderI18nKey.ORDER_NOT_VISIBLE, e.getMessage());
        }

        @Test
        @DisplayName("Mock 支付失败是业务结果：返回失败原因，不改订单状态")
        void mockFailureDoesNotTouchOrder() {
            givenOrder(order(Order.STATUS_PENDING, Order.ORDER_TYPE_NORMAL, null, plusMinutes(30)));
            when(paymentGateway.pay(any())).thenReturn(PayResult.failure("MOCK", "模拟支付失败"));

            PayResultVO vo = service.payOrder(ORDER_ID, USER_ID);

            assertFalse(vo.getSuccess());
            assertEquals("模拟支付失败", vo.getFailureReason());
            assertEquals(Order.STATUS_PENDING, vo.getStatus());
            verify(orderRepository, never()).markPaidIfPending(any(), any(), any(), any());
        }

        @Test
        @DisplayName("支付成功：条件更新影响 1 行，返回支付流水")
        void successfulPaymentUpdatesOrder() {
            givenOrder(order(Order.STATUS_PENDING, Order.ORDER_TYPE_NORMAL, null, plusMinutes(30)));
            LocalDateTime payTime = LocalDateTime.of(2026, 12, 8, 10, 0);
            when(paymentGateway.pay(any())).thenReturn(PayResult.success("MOCK", "PAY20261208", payTime));
            when(orderRepository.markPaidIfPending(ORDER_ID, "MOCK", "PAY20261208", payTime)).thenReturn(true);

            PayResultVO vo = service.payOrder(ORDER_ID, USER_ID);

            assertTrue(vo.getSuccess());
            assertEquals(Order.STATUS_PAID, vo.getStatus());
            assertEquals("PAY20261208", vo.getPayNo());
            assertEquals(payTime, vo.getPayTime());
        }

        @Test
        @DisplayName("支付与超时并发输掉时，重读已支付订单并返回成功")
        void lostRaceToTimeoutThenPaidReturnsSuccess() {
            Order pending = order(Order.STATUS_PENDING, Order.ORDER_TYPE_NORMAL, null, plusMinutes(30));
            Order paid = order(Order.STATUS_PAID, Order.ORDER_TYPE_NORMAL, null, plusMinutes(30));
            when(orderRepository.findByIdIgnoreScope(ORDER_ID))
                    .thenReturn(Optional.of(pending), Optional.of(paid));
            when(paymentGateway.pay(any()))
                    .thenReturn(PayResult.success("MOCK", "PAY001", LocalDateTime.now()));
            when(orderRepository.markPaidIfPending(any(), any(), any(), any())).thenReturn(false);

            PayResultVO vo = service.payOrder(ORDER_ID, USER_ID);

            assertTrue(vo.getSuccess());
            assertEquals(Order.STATUS_PAID, vo.getStatus());
            verify(orderRepository, times(2)).findByIdIgnoreScope(ORDER_ID);
        }

        @Test
        @DisplayName("条件更新影响 0 行且重读为已取消时抛支付已取消")
        void lostRaceToTimeoutThenCancelledFails() {
            Order pending = order(Order.STATUS_PENDING, Order.ORDER_TYPE_NORMAL, null, plusMinutes(30));
            Order cancelled = order(Order.STATUS_CANCELLED, Order.ORDER_TYPE_NORMAL, null, plusMinutes(30));
            when(orderRepository.findByIdIgnoreScope(ORDER_ID))
                    .thenReturn(Optional.of(pending), Optional.of(cancelled));
            when(paymentGateway.pay(any()))
                    .thenReturn(PayResult.success("MOCK", "PAY001", LocalDateTime.now()));
            when(orderRepository.markPaidIfPending(any(), any(), any(), any())).thenReturn(false);

            BusinessFaultException e = assertThrows(BusinessFaultException.class, () -> service.payOrder(ORDER_ID, USER_ID));

            assertEquals(OrderI18nKey.ORDER_PAY_CANCELLED, e.getMessage());
        }

        @Test
        @DisplayName("条件更新影响 0 行且重读仍是待支付时按已超时处理")
        void lostRaceThenStillPendingIsTreatedAsExpired() {
            Order pending = order(Order.STATUS_PENDING, Order.ORDER_TYPE_NORMAL, null, plusMinutes(30));
            Order stillPending = order(Order.STATUS_PENDING, Order.ORDER_TYPE_NORMAL, null, plusMinutes(30));
            when(orderRepository.findByIdIgnoreScope(ORDER_ID))
                    .thenReturn(Optional.of(pending), Optional.of(stillPending));
            when(paymentGateway.pay(any()))
                    .thenReturn(PayResult.success("MOCK", "PAY001", LocalDateTime.now()));
            when(orderRepository.markPaidIfPending(any(), any(), any(), any())).thenReturn(false);

            BusinessFaultException e = assertThrows(BusinessFaultException.class, () -> service.payOrder(ORDER_ID, USER_ID));

            assertEquals(OrderI18nKey.ORDER_PAY_EXPIRED, e.getMessage());
        }
    }

    @Nested
    @DisplayName("超时")
    class Timeout {

        @Test
        void timeoutCountsOnlyCommittedTransition() {
            givenOrderForTimeout(order(Order.STATUS_PENDING, Order.ORDER_TYPE_NORMAL, null, plusMinutes(30)));
            when(orderRepository.markTimeoutIfPending(ORDER_ID)).thenReturn(true, true, false);
            runTimeoutTransaction(false);
            verifyNoInteractions(orderMetrics);
            runTimeoutTransaction(true);
            runTimeoutTransaction(true);
            verify(orderMetrics).onOrderTimeout(Order.ORDER_TYPE_NORMAL);
        }

        private void runTimeoutTransaction(boolean commit) {
            TransactionSynchronizationManager.initSynchronization();
            TransactionSynchronizationManager.setActualTransactionActive(true);
            try {
                service.handleOrderTimeout(timeoutMessage(Order.ORDER_TYPE_NORMAL, null));
                var hooks = TransactionSynchronizationManager.getSynchronizations();
                if (commit) hooks.forEach(TransactionSynchronization::afterCommit);
                hooks.forEach(hook -> hook.afterCompletion(commit ? TransactionSynchronization.STATUS_COMMITTED
                        : TransactionSynchronization.STATUS_ROLLED_BACK));
            } finally {
                TransactionSynchronizationManager.clear();
            }
        }


        @Test
        @DisplayName("非待支付订单收到超时消息：直接跳过，不回补库存")
        void nonPendingOrderIsSkipped() {
            givenOrderForTimeout(order(Order.STATUS_PAID, Order.ORDER_TYPE_NORMAL, null, plusMinutes(30)));

            service.handleOrderTimeout(timeoutMessage(Order.ORDER_TYPE_NORMAL, null));

            verify(orderRepository, never()).markTimeoutIfPending(any());
            verifyNoInteractions(normalStockRollbackMessageProducer, seckillStockRollbackMessageProducer,
                    operLogPublisher);
        }

        @Test
        @DisplayName("条件更新影响 0 行（已支付抢先）：不回补库存、不写审计")
        void lostRaceDoesNotRollbackStock() {
            givenOrderForTimeout(order(Order.STATUS_PENDING, Order.ORDER_TYPE_NORMAL, null, plusMinutes(30)));
            when(orderRepository.markTimeoutIfPending(ORDER_ID)).thenReturn(false);

            service.handleOrderTimeout(timeoutMessage(Order.ORDER_TYPE_NORMAL, null));

            verifyNoInteractions(normalStockRollbackMessageProducer, seckillStockRollbackMessageProducer,
                    operLogPublisher);
        }

        @Test
        @DisplayName("条件更新影响 1 行：写审计并回补商品库存，普通订单不碰秒杀配额")
        void successfulTimeoutRollsBackProductStock() {
            givenOrderForTimeout(order(Order.STATUS_PENDING, Order.ORDER_TYPE_NORMAL, null, plusMinutes(30)));
            when(orderRepository.markTimeoutIfPending(ORDER_ID)).thenReturn(true);

            service.handleOrderTimeout(timeoutMessage(Order.ORDER_TYPE_NORMAL, null));

            verify(normalStockRollbackMessageProducer)
                    .sendNormalStockRollbackMessage(ORDER_ID, ORDER_NO, PRODUCT_ID, 1);
            verify(operLogPublisher).publish(any(OperLogMessage.class));
            verifyNoInteractions(seckillStockRollbackMessageProducer);
        }

        @Test
        @DisplayName("秒杀订单超时：商品库存与 Redis 秒杀配额都要回补")
        void seckillTimeoutRollsBackBothStocks() {
            givenOrderForTimeout(order(Order.STATUS_PENDING, Order.ORDER_TYPE_SECKILL, ACTIVITY_ID, plusMinutes(5)));
            when(orderRepository.markTimeoutIfPending(ORDER_ID)).thenReturn(true);

            service.handleOrderTimeout(timeoutMessage(Order.ORDER_TYPE_SECKILL, ACTIVITY_ID));

            verify(normalStockRollbackMessageProducer)
                    .sendNormalStockRollbackMessage(ORDER_ID, ORDER_NO, PRODUCT_ID, 1);
            verify(seckillStockRollbackMessageProducer)
                    .sendSeckillStockRollbackMessage(ORDER_ID, USER_ID, PRODUCT_ID, 1, ACTIVITY_ID);
        }
    }

    private void givenOrder(Order order) {
        when(orderRepository.findByIdIgnoreScope(ORDER_ID)).thenReturn(Optional.of(order));
    }

    private void givenOrderForTimeout(Order order) {
        when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.of(order));
    }

    private static SeckillOrderTimeoutMessage timeoutMessage(String orderType, Long activityId) {
        return new SeckillOrderTimeoutMessage(ORDER_ID, USER_ID, MERCHANT_ID, PRODUCT_ID, 1, orderType, activityId);
    }

    private static LocalDateTime plusMinutes(long minutes) {
        return LocalDateTime.now().plusMinutes(minutes);
    }

    private static Order order(int status, String orderType, Long activityId, LocalDateTime payExpireTime) {
        return Order.restore(ORDER_ID, ORDER_NO, USER_ID, PRODUCT_ID, "测试商品", new BigDecimal("10.00"),
                MERCHANT_ID, 1, new BigDecimal("10.00"), orderType, activityId, payExpireTime, status,
                null, null, null, LocalDateTime.now(), LocalDateTime.now());
    }
}

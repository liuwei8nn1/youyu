package com.youyu.order.application.service;

import com.youyu.common.i18n.I18N;
import com.youyu.order.domain.command.SeckillOrderCreateCmd;
import com.youyu.order.domain.model.Order;
import com.youyu.order.domain.repository.OrderRepository;
import com.youyu.order.domain.repository.ProductRepository;
import com.youyu.order.domain.service.OrderDomainService;
import com.youyu.order.infrastructure.messaging.NormalStockRollbackMessageProducer;
import com.youyu.order.infrastructure.messaging.OrderTimeoutMessageProducer;
import com.youyu.order.infrastructure.messaging.SeckillStockRollbackMessageProducer;
import com.youyu.order.infrastructure.metrics.OrderMetrics;
import com.youyu.product.api.dto.ProductDetailDTO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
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

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 秒杀建单的 MQ 消费幂等。
 * <p>
 * 订单ID沿用秒杀服务生成的「排队单号」，同一条消息重复投递时必须直接返回已有订单：
 * 再查一次商品、再扣一次库存、再发一条超时消息，都会造成重复扣减或多条延时消息。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SeckillOrderIdempotencyTest {

    private static final Long ORDER_ID = 9001L;
    private static final Long USER_ID = 1001L;
    private static final Long MERCHANT_ID = 2001L;
    private static final Long PRODUCT_ID = 5001L;
    private static final Long ACTIVITY_ID = 3001L;
    private static final String ORDER_NO = "20261208001";

    @Mock
    private OrderRepository orderRepository;
    @Mock
    private OrderDomainService orderDomainService;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private OrderTimeoutMessageProducer orderTimeoutMessageProducer;
    @Mock
    private NormalStockRollbackMessageProducer normalStockRollbackMessageProducer;
    @Mock
    private SeckillStockRollbackMessageProducer seckillStockRollbackMessageProducer;
    @Mock
    private OrderMetrics orderMetrics;

    @InjectMocks
    private OrderApplicationService service;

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
    @DisplayName("订单已存在：重复消费直接返回，不查商品、不落库、不再发超时消息")
    void existingOrderIsReturnedWithoutRebuilding() {
        Order existing = restoredOrder();
        when(orderRepository.findByIdIgnoreScope(ORDER_ID)).thenReturn(Optional.of(existing));

        Order result = service.createSeckillOrder(command());

        assertSame(existing, result);
        verifyNoInteractions(productRepository, orderDomainService, orderTimeoutMessageProducer);
        verify(orderRepository, never()).save(any());
    }

    @Test
    @DisplayName("订单不存在：正常建单一次，并发送一条超时消息")
    void absentOrderIsBuiltOnce() {
        when(orderRepository.findByIdIgnoreScope(ORDER_ID)).thenReturn(Optional.empty());
        when(productRepository.findById(PRODUCT_ID)).thenReturn(Optional.of(product()));
        Order created = restoredOrder();
        when(orderDomainService.createSeckillOrder(any())).thenReturn(created);

        service.createSeckillOrder(command());

        verify(productRepository).deductStock(PRODUCT_ID, 1, ORDER_NO);
        verify(orderRepository).save(created);
        verify(orderTimeoutMessageProducer)
                .sendOrderTimeoutMessage(ORDER_ID, USER_ID, MERCHANT_ID, PRODUCT_ID, 1, "SECKILL", ACTIVITY_ID);
    }

    private static SeckillOrderCreateCmd command() {
        return SeckillOrderCreateCmd.builder()
                .orderId(ORDER_ID)
                .userId(USER_ID)
                .productId(PRODUCT_ID)
                .quantity(1)
                .amount(new BigDecimal("10.00"))
                .activityId(ACTIVITY_ID)
                .build();
    }

    private static ProductDetailDTO product() {
        return new ProductDetailDTO(PRODUCT_ID, MERCHANT_ID, "测试商品", "测试商品描述", new BigDecimal("10.00"),
                100L, 1, false);
    }

    private static Order restoredOrder() {
        return Order.restore(ORDER_ID, ORDER_NO, USER_ID, PRODUCT_ID, "测试商品", new BigDecimal("10.00"),
                MERCHANT_ID, 1, new BigDecimal("10.00"), Order.ORDER_TYPE_SECKILL, ACTIVITY_ID,
                LocalDateTime.now().plusMinutes(5), Order.STATUS_PENDING, null, null, null,
                LocalDateTime.now(), LocalDateTime.now());
    }
}

package com.youyu.ai.infrastructure.external.adapter.order;

import com.youyu.common.model.Result;
import com.youyu.order.api.client.OrderFeignClient;
import com.youyu.order.api.dto.OrderSummaryDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 订单上下文提供器测试：数据边界（userId 校验 / 字段白名单 / 不越权调用）与降级行为。
 */
class OrderContextProviderTest {

    private static final long USER_ID = 1001L;

    private OrderFeignClient orderFeignClient;
    private OrderContextProvider provider;

    @BeforeEach
    void setUp() {
        orderFeignClient = mock(OrderFeignClient.class);
        provider = new OrderContextProvider();
        ReflectionTestUtils.setField(provider, "orderFeignClient", orderFeignClient);
    }

    @Test
    @DisplayName("userId 缺失或非法：直接返回空，不发起远程调用（数据边界第一道闸）")
    void invalidUserIdNeverCallsOrderService() {
        assertEquals("", provider.buildOrderContext(null, 10));
        assertEquals("", provider.buildOrderContext(0L, 10));
        assertEquals("", provider.buildOrderContext(-1L, 10));
        verify(orderFeignClient, never()).listByUser(anyLong(), anyInt());
    }

    @Test
    @DisplayName("正常格式化：金额按库内单位（元）展示，不除以 100；只含白名单字段")
    void formatsOrderSummaryInYuanWithoutDividingBy100() {
        OrderSummaryDTO order = new OrderSummaryDTO(
                7L, 888L, "测试巧克力", new BigDecimal("129.90"), 2,
                new BigDecimal("259.80"), "SECKILL", 2,
                LocalDateTime.of(2026, 12, 18, 9, 30),
                LocalDateTime.of(2026, 12, 18, 9, 31));
        when(orderFeignClient.listByUser(USER_ID, 10)).thenReturn(Result.success(List.of(order)));

        String context = provider.buildOrderContext(USER_ID, 10);

        assertTrue(context.contains("订单ID: 7"));
        assertTrue(context.contains("测试巧克力"));
        assertTrue(context.contains("商品ID: 888"));
        assertTrue(context.contains("单价: 129.90元"));
        assertTrue(context.contains("实付: 259.80元"));
        assertTrue(context.contains("秒杀订单"));
        assertTrue(context.contains("状态: 已发货"));
        assertTrue(context.contains("下单时间: 2026-12-18 09:30"));
        assertTrue(context.contains("支付时间: 2026-12-18 09:31"));
        // 旧实现把元当分再除以 100，会变成 1.30 / 2.60
        assertFalse(context.contains("1.30"));
        assertFalse(context.contains("2.60"));
    }

    @Test
    @DisplayName("订单服务返回非成功码：静默降级为空字符串，不影响对话")
    void nonSuccessResultDegradesToEmpty() {
        when(orderFeignClient.listByUser(USER_ID, 10))
                .thenReturn(Result.error("500", "order-service down"));

        assertEquals("", provider.buildOrderContext(USER_ID, 10));
    }

    @Test
    @DisplayName("订单服务抛异常：静默降级为空字符串，不影响对话")
    void exceptionDegradesToEmpty() {
        when(orderFeignClient.listByUser(USER_ID, 10)).thenThrow(new IllegalStateException("timeout"));

        assertEquals("", provider.buildOrderContext(USER_ID, 10));
    }

    @Test
    @DisplayName("用户无订单：返回空字符串；limit 超界时夹到 1-20")
    void emptyOrdersAndLimitClamp() {
        when(orderFeignClient.listByUser(USER_ID, 20)).thenReturn(Result.success(List.of()));

        assertEquals("", provider.buildOrderContext(USER_ID, 99));
        verify(orderFeignClient).listByUser(USER_ID, 20);
    }
}

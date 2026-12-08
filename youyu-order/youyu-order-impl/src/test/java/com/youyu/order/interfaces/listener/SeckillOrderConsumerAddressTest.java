package com.youyu.order.interfaces.listener;

import com.alibaba.fastjson2.JSON;
import com.youyu.order.api.dto.SeckillOrderMessage;
import com.youyu.order.api.dto.ShippingAddressDTO;
import com.youyu.order.application.service.OrderApplicationService;
import com.youyu.order.domain.command.SeckillOrderCreateCmd;
import com.youyu.order.infrastructure.metrics.OrderMetrics;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SeckillOrderConsumerAddressTest {

    @Mock private OrderApplicationService orderApplicationService;
    @Mock private OrderMetrics orderMetrics;
    @InjectMocks private SeckillOrderConsumer consumer;

    @Test
    void serializedSnapshotIsPassedToOrderCreation() {
        var message = message();
        var address = new ShippingAddressDTO();
        address.setReceiverName("顾客");
        address.setReceiverPhone("13800138000");
        address.setProvince("浙江省");
        address.setCity("杭州市");
        address.setDistrict("西湖区");
        address.setDetailAddress("提交时地址");
        address.setZipCode("310000");
        message.setShippingAddress(address);

        consumer.handle(JSON.toJSONString(message));

        var captor = ArgumentCaptor.forClass(SeckillOrderCreateCmd.class);
        verify(orderApplicationService).createSeckillOrder(captor.capture());
        assertEquals(9001L, captor.getValue().orderId());
        assertEquals("提交时地址", captor.getValue().shippingAddress().getDetailAddress());
        assertEquals("310000", captor.getValue().shippingAddress().getZipCode());
    }

    @Test
    void messageWithoutAddressIsRejectedAtMqBoundary() {
        assertThrows(NullPointerException.class, () -> consumer.handle(JSON.toJSONString(message())));
        verifyNoInteractions(orderApplicationService);
    }

    private SeckillOrderMessage message() {
        return new SeckillOrderMessage("9001", 1L, 2L, 5L, 2, new BigDecimal("16.00"), 7L, null);
    }
}

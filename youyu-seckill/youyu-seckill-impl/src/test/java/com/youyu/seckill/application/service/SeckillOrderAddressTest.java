package com.youyu.seckill.application.service;

import com.alibaba.fastjson2.JSON;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.exception.RateLimitException;
import com.youyu.common.i18n.I18N;
import com.youyu.order.api.dto.SeckillOrderMessage;
import com.youyu.seckill.application.dto.SeckillOrderRequest;
import com.youyu.seckill.api.constant.SeckillI18nKey;
import com.youyu.seckill.domain.model.SeckillActivity;
import com.youyu.seckill.domain.repository.UserRepository;
import com.youyu.seckill.domain.service.SeckillStockDomainService;
import com.youyu.seckill.infrastructure.messaging.SeckillOrderMessageProducer;
import com.youyu.user.api.dto.AddressDTO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.support.StaticMessageSource;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.youyu.common.exception.ClientFaultException;

@ExtendWith(MockitoExtension.class)
class SeckillOrderAddressTest {

    @Mock private SeckillStockDomainService stockDomainService;
    @Mock private SeckillOrderMessageProducer messageProducer;
    @Mock private UserRepository userRepository;
    @InjectMocks private SeckillOrderApplicationService service;

    @BeforeEach
    void prepareActivity() {
        var source = new StaticMessageSource();
        for (String key : new String[]{SeckillI18nKey.SECKILL_ADDRESS_NOT_FOUND,
                SeckillI18nKey.SECKILL_ADDRESS_REQUIRED, SeckillI18nKey.SECKILL_QUANTITY_POSITIVE,
                SeckillI18nKey.SECKILL_PRODUCT_ID_INVALID, SeckillI18nKey.SECKILL_QUEUED}) {
            source.addMessage(key, Locale.ENGLISH, key);
        }
        I18N.messageSource = source;
        I18N.localeSupplier = () -> Locale.ENGLISH;
    }

    @AfterEach
    void clearI18n() {
        I18N.messageSource = null;
        I18N.localeSupplier = null;
    }

    private void activeActivity() {
        var now = LocalDateTime.now();
        var activity = SeckillActivity.create(2L, 5L, now.minusHours(1), now.plusHours(1),
                10, 2, new BigDecimal("8.00"));
        activity.setId(7L);
        when(stockDomainService.checkUserFrequencyLimit(1L, 5L)).thenReturn(true);
        when(stockDomainService.getCachedActivity(5L)).thenReturn(activity);
    }

    @Test
    void frequencyLimitStopsBeforeReadingActivity() {
        when(stockDomainService.checkUserFrequencyLimit(1L, 5L)).thenReturn(false);
        var ex = assertThrows(RateLimitException.class, () -> service.createSeckillOrder(1L, request()));
        assertEquals(SeckillI18nKey.SECKILL_FREQUENCY_LIMIT, ex.getMessage());
        verify(stockDomainService, never()).getCachedActivity(any());
        verifyNoInteractions(messageProducer);
    }

    @Test
    void idGenerationFailureDoesNotDeductStockOrSend() {
        activeActivity();
        var address = new AddressDTO(10L, 1L, "顾客", "13800138000", "浙江省", "杭州市", "西湖区",
                "原地址", "310000", false);
        when(userRepository.findAddress(1L, 10L)).thenReturn(Optional.of(address));
        when(messageProducer.generateOrderId()).thenThrow(new IllegalStateException("clock rollback"));
        assertThrows(IllegalStateException.class, () -> service.createSeckillOrder(1L, request()));
        verify(stockDomainService, never()).deductStockAndRecordPurchase(any(), any(), any(), any(), anyLong());
        verify(messageProducer, never()).send(any());
    }

    @Test
    void unavailableAddressDoesNotOccupyStockOrPurchaseQuota() {
        activeActivity();
        when(userRepository.findAddress(1L, 10L)).thenReturn(Optional.empty());

        assertThrows(BusinessFaultException.class, () -> service.createSeckillOrder(1L, request()));

        verify(stockDomainService, never()).deductStockAndRecordPurchase(any(), any(), any(), any(), anyLong());
        verifyNoInteractions(messageProducer);
    }

    @Test
    void userServiceFailureDoesNotOccupyStockOrPurchaseQuota() {
        activeActivity();
        when(userRepository.findAddress(1L, 10L)).thenThrow(new IllegalStateException("unavailable"));

        assertThrows(IllegalStateException.class, () -> service.createSeckillOrder(1L, request()));

        verify(stockDomainService, never()).deductStockAndRecordPurchase(any(), any(), any(), any(), anyLong());
        verifyNoInteractions(messageProducer);
    }

    @Test
    void messagePreservesSelectedAddressAfterSourceAddressChanges() {
        activeActivity();
        var address = new AddressDTO(10L, 1L, "顾客", "13800138000", "浙江省", "杭州市", "西湖区",
                "原地址", "310000", false);
        when(userRepository.findAddress(1L, 10L)).thenReturn(Optional.of(address));
        when(messageProducer.generateOrderId()).thenReturn("9001");

        assertTrue(service.createSeckillOrder(1L, request()).isSuccess());
        var captor = ArgumentCaptor.forClass(SeckillOrderMessage.class);
        verify(messageProducer).send(captor.capture());
        address.setDetailAddress("已修改地址");
        var message = JSON.parseObject(JSON.toJSONString(captor.getValue()), SeckillOrderMessage.class);

        assertEquals("原地址", message.getShippingAddress().getDetailAddress());
        assertEquals("310000", message.getShippingAddress().getZipCode());
        assertEquals("13800138000", message.getShippingAddress().getReceiverPhone());
        assertEquals(new BigDecimal("16.00"), message.getAmount());
        var order = inOrder(userRepository, stockDomainService, messageProducer);
        order.verify(userRepository).findAddress(1L, 10L);
        order.verify(stockDomainService).deductStockAndRecordPurchase(eq(5L), eq(1L), eq(2), eq(2), anyLong());
        order.verify(messageProducer).send(any());
    }

    @Test
    void boundaryRejectsMissingAddressAndInvalidQuantity() {
        var request = request();
        request.setAddressId(null);
        assertThrows(ClientFaultException.class, request::validate);
        request.setAddressId(10L);
        request.setQuantity(0);
        assertThrows(ClientFaultException.class, request::validate);
    }

    private SeckillOrderRequest request() {
        var request = new SeckillOrderRequest();
        request.setProductId(5L);
        request.setQuantity(2);
        request.setAddressId(10L);
        return request;
    }
}

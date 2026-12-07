package com.youyu.order.application.service;

import com.youyu.common.exception.DomainException;
import com.youyu.common.i18n.I18N;
import com.youyu.order.api.dto.ShippingAddressDTO;
import com.youyu.order.application.dto.CreateOrderRequest;
import com.youyu.order.constant.OrderI18nKey;
import com.youyu.order.domain.command.SeckillOrderCreateCmd;
import com.youyu.order.domain.model.Order;
import com.youyu.order.domain.model.ShippingAddress;
import com.youyu.order.domain.repository.OrderRepository;
import com.youyu.order.domain.repository.ProductRepository;
import com.youyu.order.domain.repository.UserRepository;
import com.youyu.order.domain.service.OrderDomainService;
import com.youyu.order.infrastructure.external.converter.ShippingAddressConverter;
import com.youyu.order.infrastructure.messaging.OrderTimeoutMessageProducer;
import com.youyu.product.api.dto.ProductDetailDTO;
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
import java.util.Locale;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderAddressTest {

    @Mock private OrderRepository orderRepository;
    @Mock private ProductRepository productRepository;
    @Mock private UserRepository userRepository;
    @Mock private OrderDomainService orderDomainService;
    @Mock private OrderTimeoutMessageProducer orderTimeoutMessageProducer;
    @InjectMocks private OrderApplicationService service;

    @BeforeEach
    void initI18n() {
        var source = new StaticMessageSource();
        for (String key : new String[]{OrderI18nKey.ORDER_ADDRESS_NOT_FOUND, OrderI18nKey.ORDER_ADDRESS_REQUIRED,
                OrderI18nKey.ORDER_PRODUCT_ID_INVALID, OrderI18nKey.ORDER_QUANTITY_POSITIVE,
                OrderI18nKey.ORDER_RECEIVER_REQUIRED}) {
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

    @Test
    void unavailableSelectedAddressFailsBeforeProductStockIsDeducted() {
        when(productRepository.findById(5L)).thenReturn(Optional.of(product()));
        when(userRepository.findAddress(1L, 10L)).thenReturn(Optional.empty());

        assertThrows(DomainException.class, () -> service.createOrder(1L, request()));

        verify(productRepository, never()).deductStock(any(), any(), any());
        verifyNoInteractions(orderDomainService, orderRepository, orderTimeoutMessageProducer);
    }

    @Test
    void normalOrderUsesTheExplicitlySelectedAddress() {
        var address = ShippingAddressConverter.INSTANCE.toDomain(address());
        var order = Order.createNormalOrder(1L, 5L, "商品", 2L, 2, new BigDecimal("10.00"), address);
        order.setId(9001L);
        when(productRepository.findById(5L)).thenReturn(Optional.of(product()));
        when(userRepository.findAddress(1L, 10L)).thenReturn(Optional.of(address));
        when(orderDomainService.createNormalOrder(1L, 5L, "商品", 2L, 2, new BigDecimal("10.00"), address))
                .thenReturn(order);

        service.createOrder(1L, request());

        verify(orderRepository).save(order);
        assertSame(address, order.getShippingAddress());
        assertEquals("原地址", order.getShippingAddress().getDetailAddress());
    }

    @Test
    void seckillConsumerOrderUsesMessageSnapshotWithoutQueryingUserService() {
        var snapshot = ShippingAddressConverter.INSTANCE.toDomain(address());
        var cmd = SeckillOrderCreateCmd.builder().orderId(9001L).userId(1L).productId(5L)
                .quantity(2).amount(new BigDecimal("16.00")).activityId(7L).shippingAddress(snapshot).build();
        when(orderRepository.findByIdIgnoreScope(9001L)).thenReturn(Optional.empty());
        when(productRepository.findById(5L)).thenReturn(Optional.of(product()));
        when(orderDomainService.createSeckillOrder(any())).thenAnswer(invocation -> {
            var enriched = invocation.getArgument(0, SeckillOrderCreateCmd.class);
            var order = Order.createSeckillOrder(enriched);
            order.setId(enriched.orderId());
            return order;
        });

        var order = service.createSeckillOrder(cmd);

        assertSame(snapshot, order.getShippingAddress());
        assertEquals("原地址", order.getShippingAddress().getDetailAddress());
        var captor = ArgumentCaptor.forClass(SeckillOrderCreateCmd.class);
        verify(orderDomainService).createSeckillOrder(captor.capture());
        assertSame(snapshot, captor.getValue().shippingAddress());
        assertEquals(new BigDecimal("8.00"), captor.getValue().productPrice());
        verifyNoInteractions(userRepository);
    }

    @Test
    void convertersPreserveAllAddressFieldsAndUseValidatedFactory() {
        var source = address();
        var fromUser = ShippingAddressConverter.INSTANCE.toDomain(source);
        var dto = new ShippingAddressDTO();
        dto.setReceiverName(source.getReceiverName());
        dto.setReceiverPhone(source.getReceiverPhone());
        dto.setProvince(source.getProvince());
        dto.setCity(source.getCity());
        dto.setDistrict(source.getDistrict());
        dto.setDetailAddress(source.getDetailAddress());
        dto.setZipCode(source.getZipCode());
        var fromMessage = ShippingAddressConverter.INSTANCE.toDomain(dto);

        for (var result : new ShippingAddress[]{fromUser, fromMessage}) {
            assertEquals("顾客", result.getReceiverName());
            assertEquals("13800138000", result.getReceiverPhone());
            assertEquals("浙江省", result.getProvince());
            assertEquals("杭州市", result.getCity());
            assertEquals("西湖区", result.getDistrict());
            assertEquals("原地址", result.getDetailAddress());
            assertEquals("310000", result.getZipCode());
        }
        dto.setReceiverName(null);
        assertThrows(IllegalArgumentException.class, () -> ShippingAddressConverter.INSTANCE.toDomain(dto));
    }

    @Test
    void boundaryRequiresAnAddress() {
        var request = request();
        request.setAddressId(null);
        assertThrows(IllegalArgumentException.class, request::validate);
    }

    private CreateOrderRequest request() {
        var request = new CreateOrderRequest();
        request.setProductId(5L);
        request.setQuantity(2);
        request.setAddressId(10L);
        return request;
    }

    private AddressDTO address() {
        return new AddressDTO(10L, 1L, "顾客", "13800138000", "浙江省", "杭州市", "西湖区",
                "原地址", "310000", false);
    }

    private ProductDetailDTO product() {
        var product = new ProductDetailDTO();
        product.setProductName("商品");
        product.setMerchantId(2L);
        product.setPrice(new BigDecimal("10.00"));
        return product;
    }
}

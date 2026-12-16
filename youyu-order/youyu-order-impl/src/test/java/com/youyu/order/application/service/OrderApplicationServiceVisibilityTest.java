package com.youyu.order.application.service;

import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.i18n.I18N;
import com.youyu.framework.context.MerchantContextHolder;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.common.context.UserInfo;
import com.youyu.common.context.UserType;
import com.youyu.order.api.constant.OrderI18nKey;
import com.youyu.order.domain.model.Order;
import com.youyu.order.domain.repository.OrderRepository;
import com.youyu.order.domain.service.OrderDomainService;
import com.youyu.order.infrastructure.messaging.NormalStockRollbackMessageProducer;
import com.youyu.order.infrastructure.messaging.OrderTimeoutMessageProducer;
import com.youyu.order.infrastructure.messaging.SeckillStockRollbackMessageProducer;
import com.youyu.order.infrastructure.metrics.OrderMetrics;
import com.youyu.order.domain.repository.ProductRepository;
import com.youyu.order.domain.repository.UserRepository;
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
import java.util.Locale;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * {@code OrderApplicationService} 订单可见范围判定的测试。
 * <p>
 * 顾客查别人的订单曾完全无拦截，遍历 {@code /api/orders/{id}} 能拉出全平台订单
 * （含收货人姓名、电话、详细地址）。{@code @Permission} 只管身份级准入，挡不住这个。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class OrderApplicationServiceVisibilityTest {

    private static final Long ORDER_ID = 9001L;
    private static final Long ORDER_USER_ID = 1001L;
    private static final Long ORDER_MERCHANT_ID = 2001L;

    @Mock
    private OrderRepository orderRepository;
    @Mock
    private OrderDomainService orderDomainService;
    @Mock
    private OrderTimeoutMessageProducer orderTimeoutMessageProducer;
    @Mock
    private NormalStockRollbackMessageProducer normalStockRollbackMessageProducer;
    @Mock
    private SeckillStockRollbackMessageProducer seckillStockRollbackMessageProducer;
    @Mock
    private UserRepository userRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private OrderMetrics orderMetrics;

    @InjectMocks
    private OrderApplicationService orderApplicationService;

    @AfterEach
    void clearContext() {
        UserContextHolder.clear();
        MerchantContextHolder.clear();
        I18N.messageSource = null;
    }

    /**
     * 纯 POJO 测试没有 Spring 容器，I18N 不会自动装配；不初始化的话
     * {@code I18N.msg()} 会直接抛 IllegalStateException，把断言失败伪装成「环境问题」
     */
    @BeforeEach
    void initI18n() {
        StaticMessageSource source = new StaticMessageSource();
        source.addMessage(OrderI18nKey.ORDER_NOT_VISIBLE, Locale.SIMPLIFIED_CHINESE, "无权查看该订单");
        I18N.messageSource = source;
        I18N.localeSupplier = () -> Locale.SIMPLIFIED_CHINESE;
    }

    private static Order orderOf(Long userId, Long merchantId) {
        Order order = Order.createNormalOrder(userId, 5001L, "测试商品", merchantId, 1,
                new BigDecimal("10.00"), null);
        order.setId(ORDER_ID);
        return order;
    }

    private void givenOrder(Order order) {
        when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.of(order));
        // 顾客没有商户归属，走的是显式无边界查询
        when(orderRepository.findByIdIgnoreScope(ORDER_ID)).thenReturn(Optional.of(order));
    }

    private static void loginAsCustomer(Long userId) {
        UserContextHolder.setUserInfo(UserInfo.builder()
                .userId(userId)
                .userType(UserType.CUSTOMER.getValue())
                .build());
        // 请求入口会把「顾客没有商户号」同步成 null（UserContextUtils.extractAndSet）
        MerchantContextHolder.setMerchantId(null);
    }

    private static void loginAsPlatformStaff() {
        UserContextHolder.setUserInfo(UserInfo.builder()
                .userId(1L)
                .userType(UserType.STAFF.getValue())
                .merchantId(UserInfo.PLATFORM_MERCHANT_ID)
                .build());
        MerchantContextHolder.setMerchantId(MerchantContextHolder.PLATFORM_MERCHANT_ID);
    }

    private static void loginAsMerchantStaff(Long merchantId) {
        UserContextHolder.setUserInfo(UserInfo.builder()
                .userId(2L)
                .userType(UserType.STAFF.getValue())
                .merchantId(merchantId)
                .build());
        MerchantContextHolder.setMerchantId(merchantId);
    }

    @Nested
    @DisplayName("顾客")
    class Customer {

        @Test
        @DisplayName("查自己的订单可以")
        void canViewOwnOrder() {
            givenOrder(orderOf(ORDER_USER_ID, ORDER_MERCHANT_ID));
            loginAsCustomer(ORDER_USER_ID);

            assertNotNull(orderApplicationService.getOrderById(ORDER_ID));
        }

        @Test
        @DisplayName("查别人的订单被拒（原来是全平台订单裸奔）")
        void cannotViewOtherUsersOrder() {
            givenOrder(orderOf(9999L, ORDER_MERCHANT_ID));
            loginAsCustomer(ORDER_USER_ID);

            assertThrows(BusinessFaultException.class, () -> orderApplicationService.getOrderById(ORDER_ID));
        }

        @Test
        @DisplayName("顾客即便 merchantId 恰好等于订单商户，也只能按 userId 判")
        void merchantIdAloneDoesNotGrantAccess() {
            givenOrder(orderOf(ORDER_USER_ID, ORDER_MERCHANT_ID));
            loginAsCustomer(ORDER_USER_ID);

            assertNotNull(orderApplicationService.getOrderById(ORDER_ID));
        }
    }

    @Nested
    @DisplayName("商户员工")
    class MerchantStaff {

        @Test
        @DisplayName("看本商户的订单可以")
        void canViewOwnMerchantOrder() {
            givenOrder(orderOf(9999L, ORDER_MERCHANT_ID));
            loginAsMerchantStaff(ORDER_MERCHANT_ID);

            assertNotNull(orderApplicationService.getOrderById(ORDER_ID));
        }

        @Test
        @DisplayName("看别家商户的订单被拒")
        void cannotViewOtherMerchantOrder() {
            givenOrder(orderOf(ORDER_USER_ID, 7777L));
            loginAsMerchantStaff(ORDER_MERCHANT_ID);

            assertThrows(BusinessFaultException.class, () -> orderApplicationService.getOrderById(ORDER_ID));
        }
    }

    @Nested
    @DisplayName("平台")
    class PlatformStaff {

        @Test
        @DisplayName("平台自营（0）看别家商户的订单被拒")
        void cannotViewOtherMerchantOrderAsPlatformSelf() {
            givenOrder(orderOf(9999L, 7777L));
            loginAsPlatformStaff();

            assertThrows(BusinessFaultException.class, () -> orderApplicationService.getOrderById(ORDER_ID));
        }

        @Test
        @DisplayName("平台运营切换到该商户后可以看")
        void canViewAfterSwitchingMerchant() {
            givenOrder(orderOf(9999L, 7777L));
            loginAsPlatformStaff();

            MerchantContextHolder.runAsMerchant(7777L, () ->
                    assertNotNull(orderApplicationService.getOrderById(ORDER_ID)));
        }

        @Test
        @DisplayName("显式跨商户视角可以看任意商户的订单")
        void canViewAnyOrderUnderCrossMerchantScope() {
            givenOrder(orderOf(9999L, 7777L));
            loginAsPlatformStaff();

            MerchantContextHolder.runWithoutTenantScope(() ->
                    assertNotNull(orderApplicationService.getOrderById(ORDER_ID)));
        }
    }

    @Nested
    @DisplayName("报错文案")
    class ErrorMessage {

        @Test
        @DisplayName("「无权查看」与「订单不存在」用同一句，避免用返回值枚举订单号")
        void denialIsIndistinguishableFromNotFound() {
            givenOrder(orderOf(9999L, ORDER_MERCHANT_ID));
            loginAsCustomer(ORDER_USER_ID);

            final String denied = assertThrows(BusinessFaultException.class,
                    () -> orderApplicationService.getOrderById(ORDER_ID)).getMessage();

            when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.empty());
            when(orderRepository.findByIdIgnoreScope(ORDER_ID)).thenReturn(Optional.empty());
            final String notFound = assertThrows(BusinessFaultException.class,
                    () -> orderApplicationService.getOrderById(ORDER_ID)).getMessage();

            // 文案在抛出时渲染：两条路径必须落到同一句，前端才看不出「存在但无权」和「不存在」的差别
            assertEquals(notFound, denied);
            assertEquals(I18N.resolve(OrderI18nKey.ORDER_NOT_VISIBLE), denied);
        }
    }
}

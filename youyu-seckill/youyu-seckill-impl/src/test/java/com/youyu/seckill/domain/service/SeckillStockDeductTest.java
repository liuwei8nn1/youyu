package com.youyu.seckill.domain.service;

import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.i18n.I18N;
import com.youyu.framework.cache.redis.RedisUtil;
import com.youyu.seckill.api.constant.SeckillI18nKey;
import com.youyu.seckill.domain.model.SeckillActivity;
import com.youyu.seckill.domain.repository.SeckillActivityRepository;
import com.youyu.seckill.infrastructure.metrics.SeckillDeductMetrics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.support.StaticMessageSource;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockStatic;

/**
 * 秒杀库存扣减的失败分支与活动时间窗。
 * <p>
 * Lua 脚本本身在 Redis 里原子执行，单测不重复验证脚本语义；
 * 这里只验证「脚本返回值 → 业务异常」的映射不能写错：
 * {@code -1} 是库存不足、{@code -2} 是超限购，两者失败文案与后续补偿完全不同。
 */
@ExtendWith(MockitoExtension.class)
class SeckillStockDeductTest {

    private static final Long PRODUCT_ID = 5001L;
    private static final Long USER_ID = 1001L;
    private static final Long MERCHANT_ID = 2001L;

    @Mock
    private SeckillActivityRepository activityRepository;

    @Mock
    private SeckillDeductMetrics deductMetrics;

    @InjectMocks
    private SeckillStockDomainService service;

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
    @DisplayName("Lua 返回值映射")
    class DeductResult {

        @Test
        @DisplayName("返回 -1：库存不足")
        void minusOneMeansStockInsufficient() {
            BusinessFaultException e = deductWithLuaResult(-1L);

            assertEquals(SeckillI18nKey.SECKILL_STOCK_INSUFFICIENT, e.getMessage());
        }

        @Test
        @DisplayName("返回 null：按库存不足处理，不能当成扣减成功")
        void nullMeansStockInsufficient() {
            BusinessFaultException e = deductWithLuaResult(null);

            assertEquals(SeckillI18nKey.SECKILL_STOCK_INSUFFICIENT, e.getMessage());
        }

        @Test
        @DisplayName("返回 -2：超过每人限购")
        void minusTwoMeansLimitExceeded() {
            BusinessFaultException e = deductWithLuaResult(-2L);

            assertEquals(SeckillI18nKey.SECKILL_LIMIT_EXCEEDED, e.getMessage());
        }

        @Test
        @DisplayName("返回剩余库存：原样透出")
        void positiveResultReturnsRemainingStock() {
            try (MockedStatic<RedisUtil> redis = mockStatic(RedisUtil.class)) {
                redis.when(() -> RedisUtil.executeLuaScript(anyString(), anyList(), anyList(), eq(Long.class)))
                        .thenReturn(7L);

                Long remaining = service.deductStockAndRecordPurchase(PRODUCT_ID, USER_ID, 1, 2, 3600);

                assertEquals(7L, remaining);
            }
        }

        private BusinessFaultException deductWithLuaResult(Long luaResult) {
            try (MockedStatic<RedisUtil> redis = mockStatic(RedisUtil.class)) {
                redis.when(() -> RedisUtil.executeLuaScript(anyString(), anyList(), anyList(), eq(Long.class)))
                        .thenReturn(luaResult);
                return assertThrows(BusinessFaultException.class,
                        () -> service.deductStockAndRecordPurchase(PRODUCT_ID, USER_ID, 1, 1, 3600));
            }
        }
    }

    @Nested
    @DisplayName("活动时间窗")
    class ActivityTimeWindow {

        @Test
        @DisplayName("未开始的活动拒绝下单")
        void notStartedActivityRejected() {
            SeckillActivity activity = activity(now().plusHours(1), now().plusHours(2));

            BusinessFaultException e = assertThrows(BusinessFaultException.class, activity::assertActive);

            assertEquals(SeckillI18nKey.SECKILL_NOT_STARTED, e.getMessage());
            assertTrue(activity.isNotStarted());
            assertFalse(activity.isStarted());
        }

        @Test
        @DisplayName("已结束的活动拒绝下单")
        void endedActivityRejected() {
            SeckillActivity activity = activity(now().minusHours(2), now().minusHours(1));

            BusinessFaultException e = assertThrows(BusinessFaultException.class, activity::assertActive);

            assertEquals(SeckillI18nKey.SECKILL_ENDED, e.getMessage());
            assertTrue(activity.isEnded());
            assertTrue(activity.isStarted());
        }

        @Test
        @DisplayName("进行中的活动放行")
        void activeActivityPasses() {
            SeckillActivity activity = activity(now().minusHours(1), now().plusHours(1));

            assertDoesNotThrow(activity::assertActive);
            assertTrue(activity.isStarted());
            assertFalse(activity.isEnded());
            assertFalse(activity.isNotStarted());
        }

        private SeckillActivity activity(LocalDateTime start, LocalDateTime end) {
            return SeckillActivity.create(MERCHANT_ID, PRODUCT_ID, start, end, 10, 1,
                    new BigDecimal("8.00"));
        }

        private LocalDateTime now() {
            return LocalDateTime.now();
        }
    }
}

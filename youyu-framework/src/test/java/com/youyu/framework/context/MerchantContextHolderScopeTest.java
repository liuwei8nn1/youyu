package com.youyu.framework.context;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 作用域声明规则测试
 * <p>
 * 锁住三条口径：
 * <ol>
 *     <li>登录态与声明态分开：登录态不参与 {@code hasScope()}，只做兜底取值；</li>
 *     <li>只许收窄：平台作用域里可以再声明某商户，恢复后回到平台；</li>
 *     <li>禁止横向/向上：商户作用域里声明平台或另一个商户直接抛；异常后不残留作用域。</li>
 * </ol>
 */
public class MerchantContextHolderScopeTest {

    @AfterEach
    public void tearDown() {
        MerchantContextHolder.clear();
        UserContextHolder.clear();
    }

    // ==================== 登录态 vs 声明态 ====================

    @Test
    public void testLoginMerchantIsNotADeclaration() {
        MerchantContextHolder.setMerchantId(5L);

        assertEquals(5L, MerchantContextHolder.currentMerchantId());
        assertFalse(MerchantContextHolder.hasScope(), "登录态不算声明，否则声明全量会被误判成越界");
    }

    @Test
    public void testCrossMerchantOverridesLoginMerchant() {
        MerchantContextHolder.setMerchantId(5L);

        // 跨商户视角没有「当前商户」，优先于登录态商户号
        MerchantContextHolder.runWithoutTenantScope(() -> {
            assertNull(MerchantContextHolder.currentMerchantId(), "跨商户视角不归属任何商户");
            assertTrue(MerchantContextHolder.isCrossMerchant());
            assertTrue(MerchantContextHolder.hasScope());
        });
        assertEquals(5L, MerchantContextHolder.currentMerchantId(), "退出声明后回到登录态");
        assertFalse(MerchantContextHolder.isCrossMerchant());
    }

    // ==================== 只许收窄 ====================

    @Test
    public void testCrossMerchantScopeCanNarrowToMerchant() {
        MerchantContextHolder.setMerchantId(MerchantContextHolder.PLATFORM_MERCHANT_ID);

        MerchantContextHolder.runWithoutTenantScope(() -> {
            assertTrue(MerchantContextHolder.isCrossMerchant());

            MerchantContextHolder.runAsMerchant(7L, () -> {
                assertEquals(7L, MerchantContextHolder.currentMerchantId());
                assertFalse(MerchantContextHolder.isCrossMerchant(), "栈里有具体商户时以更窄的商户为准");
            });

            assertNull(MerchantContextHolder.currentMerchantId(), "收窄结束后恢复外层跨商户视角");
            assertTrue(MerchantContextHolder.isCrossMerchant());
        });

        assertEquals(MerchantContextHolder.PLATFORM_MERCHANT_ID, MerchantContextHolder.currentMerchantId());
        assertFalse(MerchantContextHolder.isCrossMerchant());
    }

    @Test
    public void testSameMerchantMayBeDeclaredAgain() {
        MerchantContextHolder.runAsMerchant(7L, () ->
                MerchantContextHolder.runAsMerchant(7L, () ->
                        assertEquals(7L, MerchantContextHolder.currentMerchantId())));
        assertFalse(MerchantContextHolder.hasScope(), "两层退出后不应残留");
    }

    @Test
    public void testMerchantScopeCannotEscalateToPlatform() {
        AtomicReference<Throwable> thrown = new AtomicReference<>();
        MerchantContextHolder.runAsMerchant(7L, () -> {
            IllegalStateException ex = assertThrows(IllegalStateException.class,
                    () -> MerchantContextHolder.runWithoutTenantScope(() -> { }));
            thrown.set(ex);
            assertEquals(7L, MerchantContextHolder.currentMerchantId(),
                    "越界声明被拒后，外层商户作用域必须完好");
        });
        assertTrue(thrown.get().getMessage().contains("商户 7"), "异常信息要指出当前所处商户");
    }

    @Test
    public void testMerchantScopeCannotSwitchToAnotherMerchant() {
        MerchantContextHolder.runAsMerchant(7L, () ->
                assertThrows(IllegalStateException.class,
                        () -> MerchantContextHolder.runAsMerchant(8L, () -> { })));
    }

    @Test
    public void testScopeIsClearedWhenActionThrows() {
        assertThrows(IllegalStateException.class, () ->
                MerchantContextHolder.runWithoutTenantScope(() -> {
                    throw new IllegalStateException("业务异常");
                }));

        assertFalse(MerchantContextHolder.hasScope(), "finally 必须清理，线程池复用不能残留平台作用域");
    }

    // ==================== 空值与无上下文 ====================

    @Test
    public void testNullMerchantIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> MerchantContextHolder.runAsMerchant(null, () -> { }));
    }

    @Test
    public void testNoLoginNoScopeReturnsNull() {
        assertNull(MerchantContextHolder.currentMerchantId());
        assertFalse(MerchantContextHolder.hasScope());
    }

    @Test
    public void testCallVariantsReturnValue() {
        MerchantContextHolder.setMerchantId(5L);
        AtomicLong seen = new AtomicLong();
        Long result = MerchantContextHolder.callAsMerchant(9L, () -> {
            seen.set(MerchantContextHolder.currentMerchantId());
            return 42L;
        });
        assertEquals(42L, result);
        assertEquals(9L, seen.get());

        assertNull(MerchantContextHolder.callWithoutTenantScope(MerchantContextHolder::currentMerchantId),
                "跨商户视角没有当前商户号");
        assertTrue(MerchantContextHolder.callWithoutTenantScope(MerchantContextHolder::isCrossMerchant));
        assertEquals(5L, MerchantContextHolder.currentMerchantId());
    }
}

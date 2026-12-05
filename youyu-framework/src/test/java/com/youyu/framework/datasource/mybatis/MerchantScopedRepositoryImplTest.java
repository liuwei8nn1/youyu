package com.youyu.framework.datasource.mybatis;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.youyu.framework.context.MerchantContextHolder;
import com.youyu.common.context.UserInfo;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.common.context.UserType;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * 商户数据边界测试
 * <p>
 * 验证 {@link MerchantScopedRepositoryImpl} 的核心约定：
 * <ol>
 *     <li>商户员工的所有读写入口都被强制加上 {@code merchant_id = ?}</li>
 *     <li>平台员工（merchantId 为 0）不受限制，可见全平台数据</li>
 *     <li>遇到不支持字符串列名的 wrapper 直接抛异常，绝不静默放行（fail closed）</li>
 *     <li><b>没有商户归属时直接抛异常</b>（fail closed）：异步线程必须用
 *         {@link MerchantContextHolder#runAsPlatform(Runnable)} 等显式声明，
 *         顾客则由业务层「先取回、再按 userId 判归属」</li>
 * </ol>
 * 纯 POJO 测试，不需要 Spring 容器 / 数据库 / Nacos。
 */
public class MerchantScopedRepositoryImplTest {

    private final TestRepository repository = new TestRepository();

    @AfterEach
    public void tearDown() {
        UserContextHolder.clear();
        MerchantContextHolder.clear();
    }

    // ==================== 1. 商户员工：强制加条件 ====================

    @Test
    public void testMerchantStaffGetsScopedCondition() {
        loginAsMerchantStaff(10L);

        String sql = repository.scopeSql(new SmartQueryWrapper<TestDO>().eq("product_name", "手机"));

        assertTrue(sql.contains("merchant_id"), "商户员工的查询必须带 merchant_id 条件，实际 SQL: " + sql);
        assertTrue(sql.contains("product_name"), "原有业务条件不能丢，实际 SQL: " + sql);
    }

    @Test
    public void testMerchantStaffUpdateWrapperAlsoScoped() {
        loginAsMerchantStaff(10L);

        String sql = repository.scopeSql(new UpdateWrapper<TestDO>().eq("status", 0));

        assertTrue(sql.contains("merchant_id"), "更新操作同样受商户边界约束，实际 SQL: " + sql);
    }

    /**
     * 两次 scope 的条件是 AND 关系——不能因为重复 append 而互相覆盖
     */
    @Test
    public void testScopeIsCumulative() {
        loginAsMerchantStaff(10L);

        String sql = repository.scopeSql(new SmartQueryWrapper<TestDO>().eq("merchant_id", 999L));

        // 业务方自己写的条件保留，商户边界再 AND 一个
        assertEquals(2, count(sql, "merchant_id"), "两个 merchant_id 条件都应存在（业务条件 + 边界条件），SQL: " + sql);
    }

    // ==================== 2. 平台员工：不受限制；顾客：fail closed ====================

    @Test
    public void testPlatformStaffNotScoped() {
        loginAsPlatformStaff();

        String sql = repository.scopeSql(new SmartQueryWrapper<TestDO>().eq("product_name", "手机"));

        assertFalse(sql.contains("merchant_id"), "平台员工可见全平台数据，不应加商户条件，实际 SQL: " + sql);
        assertFalse(repository.isMerchantScopedNow(), "平台员工的 isMerchantScoped 应为 false");
    }

    /**
     * 顾客没有商户归属：不能再凭「已登录」放行
     * <p>
     * 放行等于让任何顾客绕开商户过滤读到全平台数据。顾客要查自己的数据（如自己的订单），
     * 应由业务层「先按主键取回、再按 userId 判归属」，或走仓储的显式无边界方法。
     */
    @Test
    public void testCustomerFailsClosed() {
        // 顾客不属于任何商户
        UserContextHolder.setUserInfo(UserInfo.builder()
                .userId(100L)
                .userType(UserType.CUSTOMER.getValue())
                .build());
        MerchantContextHolder.setMerchantId(null);

        try {
            repository.scopeSql(new SmartQueryWrapper<TestDO>().eq("status", 1));
            fail("顾客没有商户归属，访问受边界约束的数据必须 fail closed");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage().contains("没有商户归属"), "异常信息应说明缺少商户归属，实际: " + e.getMessage());
        }
    }

    /**
     * 登录请求里也能再声明平台作用域：登录态商户号不等于「已声明作用域」
     * <p>
     * C 端顾客下单要按 productId 做跨商户的公开查询，商户员工在管理端预览同理。
     * 若两个来源共用一个 ThreadLocal，这里会被误判成「嵌套声明」直接抛异常。
     */
    @Test
    public void testRunAsPlatformInsideLoggedInRequest() {
        loginAsMerchantStaff(10L);

        String[] captured = new String[1];
        MerchantContextHolder.runAsPlatform(
                () -> captured[0] = repository.scopeSql(new SmartQueryWrapper<TestDO>().eq("status", 1)));

        assertFalse(captured[0].contains("merchant_id"),
                "显式平台作用域优先于登录态商户号，实际 SQL: " + captured[0]);
        // 退出声明后登录态商户号仍在，边界重新生效
        assertTrue(repository.scopeSql(new SmartQueryWrapper<TestDO>().eq("status", 1)).contains("merchant_id"),
                "退出声明后应回到登录态商户的边界");
    }

    /**
     * 无登录上下文（MQ 消费线程 / 定时任务）必须 fail closed，
     * 不能再像以前那样「拿不到 merchantId 就静默放行」——
     * 那等于让任何漏带上下文的异步入口自动获得全表可见性。
     */
    @Test
    public void testAnonymousFailsClosed() {
        UserContextHolder.clear();
        assertNull(UserContextHolder.getMerchantId());

        try {
            repository.scopeSql(new SmartQueryWrapper<TestDO>().eq("status", 1));
            fail("无登录上下文且未声明平台身份时必须抛异常，否则异步入口会静默获得全平台可见性");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage().contains("runAsPlatform"),
                    "异常信息应提示如何声明平台身份，实际: " + e.getMessage());
        }
    }

    // ==================== 3. 显式平台作用域 ====================

    /**
     * 显式声明平台身份后，无上下文也能访问（MQ 消费者就是这么跑的）
     */
    @Test
    public void testRunAsPlatformAllowsAnonymous() {
        UserContextHolder.clear();

        String[] captured = new String[1];
        MerchantContextHolder.runAsPlatform(
                () -> captured[0] = repository.scopeSql(new SmartQueryWrapper<TestDO>().eq("status", 1)));

        assertFalse(captured[0].contains("merchant_id"),
                "显式平台作用域下不加商户条件，实际 SQL: " + captured[0]);
    }

    /**
     * 无登录上下文时用 runAsMerchant 代表某个商户执行：边界仍然生效（加 merchant_id），
     * 这比 runAsPlatform 更安全，MQ 消息带商户号时应该用它
     */
    @Test
    public void testRunAsMerchantScopesWithoutLogin() {
        UserContextHolder.clear();

        String[] captured = new String[1];
        boolean[] scoped = new boolean[1];
        MerchantContextHolder.runAsMerchant(9L, () -> {
            captured[0] = repository.scopeSql(new SmartQueryWrapper<TestDO>().eq("status", 1));
            scoped[0] = repository.isMerchantScopedNow();
        });

        assertTrue(captured[0].contains("merchant_id"),
                "runAsMerchant 必须继续加商户条件，否则异步链路等于放弃数据边界，实际 SQL: " + captured[0]);
        assertTrue(scoped[0], "商户作用域下 isMerchantScoped 应为 true");
    }

    /**
     * 商户作用域退出后必须清掉，否则线程池复用会把商户带到下一个任务
     */
    @Test
    public void testRunAsMerchantClearedAfterExit() {
        MerchantContextHolder.runAsMerchant(9L, () -> { });

        assertNull(MerchantContextHolder.currentMerchantId(), "退出作用域后不应残留商户号");
        assertFalse(MerchantContextHolder.hasScope(), "退出作用域后不应残留声明");
    }

    /**
     * 平台作用域必须在线程复用后不残留（finally 清理）
     */
    @Test
    public void testRunAsPlatformClearedAfterNormalExit() {
        MerchantContextHolder.runAsPlatform(() -> { });
        assertFalse(MerchantContextHolder.isPlatformScope(), "正常返回后平台标记必须清除");
    }

    @Test
    public void testRunAsPlatformClearedAfterException() {
        try {
            MerchantContextHolder.runAsPlatform(() -> {
                throw new RuntimeException("boom");
            });
            fail("应向上抛出业务异常");
        } catch (RuntimeException expected) {
            assertEquals("boom", expected.getMessage());
        }
        assertFalse(MerchantContextHolder.isPlatformScope(), "抛异常后平台标记也必须清除");
    }

    /**
     * 嵌套声明会破坏标记恢复，直接拒绝
     */
    @Test
    public void testNestedRunAsPlatformRejected() {
        try {
            MerchantContextHolder.runAsPlatform(() ->
                    MerchantContextHolder.runAsPlatform(() -> { }));
            fail("平台作用域嵌套调用必须拒绝，否则内层 finally 会提前清掉外层标记");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage().contains("嵌套"), "异常信息应说明是嵌套问题，实际: " + e.getMessage());
        }
        assertFalse(MerchantContextHolder.isPlatformScope());
    }

    // ==================== 3. fail closed：不支持的 wrapper 直接拒绝 ====================

    @Test
    public void testLambdaQueryWrapperRejected() {
        loginAsMerchantStaff(10L);

        try {
            repository.scopeSql(new LambdaQueryWrapper<TestDO>().eq(TestDO::getProductName, "手机"));
            fail("LambdaQueryWrapper 不支持字符串列名，必须抛异常而不是静默放行");
        } catch (IllegalStateException e) {
            assertNotNull(e.getMessage());
            assertTrue(e.getMessage().contains("SmartQueryWrapper"),
                    "异常信息应说明该用哪种 wrapper，实际: " + e.getMessage());
        }
    }

    @Test
    public void testPlainQueryWrapperRejected() {
        loginAsMerchantStaff(10L);

        try {
            repository.scopeSql(new QueryWrapper<TestDO>().eq("status", 1));
            fail("原生 QueryWrapper 不支持字符串列名，必须抛异常而不是静默放行");
        } catch (IllegalStateException e) {
            assertNotNull(e.getMessage());
        }
    }

    /**
     * 平台员工没有边界需要注入，不支持的 wrapper 无需拦截（不注入 = 不需要字符串列名）
     */
    @Test
    public void testUnsupportedWrapperAllowedForPlatformStaff() {
        loginAsPlatformStaff();

        LambdaQueryWrapper<TestDO> wrapper = new LambdaQueryWrapper<>();
        assertSame(wrapper, repository.scope(wrapper));
    }

    // ==================== 4. 写入侧：归属纠正 ====================

    @Test
    public void testMerchantStaffCannotForgeMerchantId() {
        loginAsMerchantStaff(10L);

        TestDO entity = new TestDO();
        entity.setMerchantId(999L);   // 伪造：想把自己写进别家商户
        repository.fill(entity);

        assertEquals(Long.valueOf(10L), entity.getMerchantId(),
                "商户员工的写入归属必须被强制纠正为当前商户");
    }

    @Test
    public void testPlatformStaffKeepsExplicitMerchantId() {
        loginAsPlatformStaff();

        TestDO entity = new TestDO();
        entity.setMerchantId(10L);    // 平台代建商户商品：显式指定应保留
        repository.fill(entity);

        assertEquals(Long.valueOf(10L), entity.getMerchantId(),
                "平台员工的显式商户归属不应被覆盖");
    }

    // ==================== 辅助 ====================

    private void loginAsMerchantStaff(Long merchantId) {
        UserContextHolder.setUserInfo(UserInfo.builder()
                .userId(2L)
                .userType(UserType.STAFF.getValue())
                .merchantId(merchantId)
                .isOwner(true)
                .build());
        // 请求入口（UserContextUtils.extractAndSet）会同步商户号，测试里手工模拟这一步：
        // 仓储只从 MerchantContextHolder 取商户号，不再回读 UserInfo
        MerchantContextHolder.setMerchantId(merchantId);
        assertTrue(UserContextHolder.isMerchantScoped());
    }

    private void loginAsPlatformStaff() {
        UserContextHolder.setUserInfo(UserInfo.builder()
                .userId(1L)
                .userType(UserType.STAFF.getValue())
                .merchantId(null)
                .build());
        MerchantContextHolder.setMerchantId(MerchantContextHolder.PLATFORM_MERCHANT_ID);
    }

    private static int count(String haystack, String needle) {
        int n = 0;
        int idx = 0;
        while ((idx = haystack.indexOf(needle, idx)) >= 0) {
            n++;
            idx += needle.length();
        }
        return n;
    }

    // ==================== 测试夹具 ====================

    @Data
    @EqualsAndHashCode(callSuper = true)
    public static class TestDO extends LogicDeleteBaseDO implements MerchantScoped {
        private Long merchantId;
        private String productName;
    }

    public interface TestMapper extends BaseDao<TestDO> {
    }

    /**
     * 把基类的 protected 方法暴露出来，便于断言
     */
    static class TestRepository extends MerchantScopedRepositoryImpl<TestDO, TestMapper, Long> {

        String scopeSql(Wrapper<TestDO> wrapper) {
            Wrapper<TestDO> scoped = scope(wrapper);
            return scoped == null ? "" : scoped.getTargetSql();
        }

        void fill(TestDO entity) {
            fillMerchantId(entity);
        }

        boolean isMerchantScopedNow() {
            return isMerchantScoped();
        }
    }
}

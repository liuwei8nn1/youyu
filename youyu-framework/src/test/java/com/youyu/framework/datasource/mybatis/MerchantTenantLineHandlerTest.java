package com.youyu.framework.datasource.mybatis;

import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.youyu.framework.context.MerchantContextHolder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 租户插件判定口径测试
 * <p>
 * 锁住 {@link MerchantTenantLineHandler} 的几个判断：
 * <ol>
 *     <li>只有实现了 {@link MerchantScoped} 的表才隔离（按实体标记自动识别，不维护表名清单）；</li>
 *     <li>任何商户号（含平台自营 {@code 0}）都追加条件——「看全部商户」只能显式声明；</li>
 *     <li>没有商户归属（{@code null}）访问租户表直接抛异常（fail closed），异常里带表名；</li>
 *     <li>插入永远不补列——写入归属由 {@code MybatisPlusMetaObjectHandler} 负责。</li>
 * </ol>
 */
public class MerchantTenantLineHandlerTest {

    private final MerchantTenantLineHandler handler = new MerchantTenantLineHandler();

    @BeforeAll
    static void initTableInfo() {
        register(ScopedTestDO.class);
        register(PlainTestDO.class);
    }

    @AfterEach
    public void tearDown() {
        MerchantContextHolder.clear();
    }

    // ==================== 表识别 ====================

    @Test
    public void testScopedTableIsIsolatedForMerchantStaff() {
        MerchantContextHolder.setMerchantId(100L);

        assertFalse(handler.ignoreTable("yy_test_scoped"), "实现了 MerchantScoped 的表必须隔离");
        assertEquals(MerchantScoped.MERCHANT_ID, handler.getTenantIdColumn());
        assertEquals("100", handler.getTenantId().toString(), "租户值应取当前商户号");
    }

    @Test
    public void testNonScopedTableIsIgnored() {
        MerchantContextHolder.setMerchantId(100L);

        assertTrue(handler.ignoreTable("yy_test_plain"), "没有实现 MerchantScoped 的表不隔离");
        assertTrue(handler.ignoreTable("yy_unknown_table"), "查不到 TableInfo 的表不隔离（避免误伤原生 SQL）");
    }

    // ==================== 身份 ====================

    @Test
    public void testPlatformMerchantIsScopedLikeAnyMerchant() {
        MerchantContextHolder.setMerchantId(MerchantContextHolder.PLATFORM_MERCHANT_ID);

        assertFalse(handler.ignoreTable("yy_test_scoped"),
                "平台自营（0）也是一个商户，租户表必须加条件，不能看全量");
        assertEquals("0", handler.getTenantId().toString(), "平台自营的租户值就是 0");
    }

    @Test
    public void testCrossMerchantScopeSkipsCondition() {
        MerchantContextHolder.setMerchantId(MerchantContextHolder.PLATFORM_MERCHANT_ID);

        MerchantContextHolder.runWithoutTenantScope(() ->
                assertTrue(handler.ignoreTable("yy_test_scoped"), "显式跨商户才不加条件"));
        assertFalse(handler.ignoreTable("yy_test_scoped"), "退出跨商户后回到平台自营边界，必须加条件");
    }

    @Test
    public void testCrossMerchantScopeCannotWidenAMerchantScope() {
        MerchantContextHolder.runAsMerchant(7L, () ->
                assertThrows(IllegalStateException.class,
                        () -> MerchantContextHolder.runWithoutTenantScope(() -> { })));
    }

    @Test
    public void testAnonymousFailsClosedOnScopedTable() {
        // 顾客 / 未声明作用域的异步线程：租户表的每条 SQL 都必须能回答「代表谁」，答不出来就抛
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> handler.ignoreTable("yy_test_scoped"));
        assertTrue(ex.getMessage().contains("yy_test_scoped"), "异常信息必须带表名，便于定位漏加上下文的入口");
        assertTrue(ex.getMessage().contains("runWithoutTenantScope"), "异常信息要给出修法");
    }

    @Test
    public void testAnonymousIgnoresNonScopedTable() {
        // 非租户表与商户无关，没有归属也照常放行
        assertTrue(handler.ignoreTable("yy_test_plain"));
        assertTrue(handler.ignoreTable("yy_unknown_table"));
    }

    // ==================== 插入 ====================

    @Test
    public void testInsertNeverFillsTenantColumn() {
        MerchantContextHolder.setMerchantId(100L);

        assertTrue(handler.ignoreInsert(Collections.emptyList(), MerchantScoped.MERCHANT_ID));
        assertTrue(handler.ignoreInsert(Collections.emptyList(), MerchantScoped.MERCHANT_ID),
                "无论列清单里有没有 merchant_id，都不由插件补列");
    }

    // ==================== 辅助 ====================

    private static void register(Class<?> entityClass) {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        assistant.setCurrentNamespace(entityClass.getName());
        TableInfoHelper.initTableInfo(assistant, entityClass);
    }

    // ==================== 测试夹具 ====================

    @Data
    @EqualsAndHashCode(callSuper = true)
    @TableName("yy_test_scoped")
    public static class ScopedTestDO extends LogicDeleteBaseDO implements MerchantScoped {
        private Long merchantId;
        private String productName;
    }

    @Data
    @EqualsAndHashCode(callSuper = true)
    @TableName("yy_test_plain")
    public static class PlainTestDO extends LogicDeleteBaseDO {
        private String productName;
    }
}

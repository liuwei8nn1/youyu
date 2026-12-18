package com.youyu.framework.datasource.mybatis;

import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.youyu.framework.context.MerchantContextHolder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 租户改写对「真实 SQL 形状」的兼容性测试
 * <p>
 * 项目里除了 MP 自动生成的 CRUD，还有 11 条手写注解 SQL。租户插件是按 SQL 语法树改写的，
 * 语法树解析不了就等于接口直接报错，所以这里把用到的形状逐个过一遍：
 * <ul>
 *   <li>带 {@code LIMIT ?} / {@code ORDER BY} 的查询；</li>
 *   <li>{@code SELECT ... FOR UPDATE}；</li>
 *   <li>函数与类型转换：{@code CURRENT_TIMESTAMP}、{@code CAST(? AS TEXT)}、{@code jsonb_build_array}、{@code @>}；</li>
 *   <li>条件聚合 {@code COUNT(*) FILTER (WHERE ...)}（AI 用量统计的 INSERT ... SELECT）；</li>
 *   <li>{@code INSERT ... ON CONFLICT ... DO NOTHING}（VALUES 与 SELECT 两种写法）；</li>
 *   <li>{@code UPDATE ... SET stock = stock - ?}（列自引用）。</li>
 * </ul>
 * 升级 MyBatis-Plus / jsqlparser 后先跑这个测试。
 */
public class TenantSqlShapeTest {

    private final ExposedInterceptor interceptor = new ExposedInterceptor(new MerchantTenantLineHandler());

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        assistant.setCurrentNamespace(ScopedTestDO.class.getName());
        TableInfoHelper.initTableInfo(assistant, ScopedTestDO.class);
    }

    @AfterEach
    public void tearDown() {
        MerchantContextHolder.clear();
    }

    @Test
    public void testPlatformMerchantSelectIsScopedToZero() {
        MerchantContextHolder.setMerchantId(MerchantContextHolder.PLATFORM_MERCHANT_ID);

        String sql = interceptor.select("SELECT * FROM yy_test_scoped WHERE status = 1");

        assertTrue(sql.contains("merchant_id = 0"),
                "平台自营只查自己那部分数据，实际: " + sql);
    }

    @Test
    public void testCrossMerchantSelectHasNoTenantCondition() {
        MerchantContextHolder.setMerchantId(MerchantContextHolder.PLATFORM_MERCHANT_ID);

        MerchantContextHolder.runWithoutTenantScope(() -> {
            String sql = interceptor.select("SELECT * FROM yy_test_scoped WHERE status = 1");
            assertFalse(sql.contains("merchant_id"), "显式跨商户才不加条件，实际: " + sql);
        });
    }

    @Test
    public void testSelectWithOrderByAndLimit() {
        MerchantContextHolder.setMerchantId(100L);

        String sql = interceptor.select(
                "SELECT * FROM yy_test_scoped WHERE delete_time <> 0 AND delete_time < ? "
                        + "ORDER BY delete_time LIMIT ?");

        assertTrue(sql.contains("merchant_id = 100"), "分页/排序查询应被加上商户条件，实际: " + sql);
        assertTrue(sql.contains("delete_time < ?"), "原有条件不能丢，实际: " + sql);
        assertTrue(sql.indexOf("merchant_id") < sql.indexOf("LIMIT"),
                "条件必须在 LIMIT 之前，否则语法错，实际: " + sql);
    }

    @Test
    public void testSelectForUpdate() {
        MerchantContextHolder.setMerchantId(100L);

        String sql = interceptor.select("SELECT * FROM yy_test_scoped WHERE id = ? FOR UPDATE");

        assertTrue(sql.contains("merchant_id = 100"), "行锁查询同样要带商户条件，实际: " + sql);
        assertTrue(sql.toUpperCase().contains("FOR UPDATE"), "行锁语义不能丢，实际: " + sql);
        assertTrue(sql.indexOf("merchant_id") < sql.indexOf("FOR UPDATE"),
                "条件必须在 FOR UPDATE 之前，否则语法错，实际: " + sql);
    }

    @Test
    public void testSelectCountWithCaseWhen() {
        MerchantContextHolder.setMerchantId(100L);

        String sql = interceptor.select(
                "SELECT SUM(CASE WHEN message_kind = 1 THEN 1 ELSE 0 END) AS notice_count FROM yy_test_scoped "
                        + "WHERE status = 1 AND NOT EXISTS (SELECT 1 FROM yy_message_user_state s "
                        + "WHERE s.message_id = id AND s.identity_id = ?)");

        assertTrue(sql.contains("merchant_id = 100"), "聚合查询也要带商户条件，实际: " + sql);
    }

    @Test
    public void testCountFilterParses() {
        MerchantContextHolder.setMerchantId(100L);

        String selectSql = interceptor.select(
                "SELECT COUNT(*) FILTER (WHERE status = 1), COUNT(*) FILTER (WHERE status = 0) "
                        + "FROM yy_test_scoped WHERE status IS NOT NULL GROUP BY product_name");
        assertTrue(selectSql.contains("merchant_id = 100"),
                "带 FILTER 的聚合查询也要带商户条件，实际: " + selectSql);

        // AI 用量统计的真实形状：INSERT ... SELECT + 多个 COUNT(*) FILTER + GROUP BY
        String insertSql = interceptor.insert(
                "INSERT INTO yy_test_agg (product_name, success_count, fail_count) "
                        + "SELECT t.product_name, COUNT(*) FILTER (WHERE t.status = 1), "
                        + "COUNT(*) FILTER (WHERE t.status = 0) "
                        + "FROM yy_test_scoped t WHERE t.create_time >= ? AND t.create_time < ? "
                        + "GROUP BY t.product_name");
        assertTrue(insertSql.toUpperCase().contains("FILTER"),
                "FILTER 条件聚合不能被改写坏，实际: " + insertSql);
    }

    @Test
    public void testSelectWithJsonFunction() {
        MerchantContextHolder.setMerchantId(100L);

        String sql = interceptor.select(
                "SELECT id FROM yy_test_scoped WHERE status = 1 AND (audience_type = 1 "
                        + "OR (audience_type = 3 AND audience_value @> "
                        + "jsonb_build_array(CAST(? AS TEXT))))");

        assertTrue(sql.contains("merchant_id = 100"), "含 JSONB 包含条件的查询也要能改写，实际: " + sql);
    }

    @Test
    public void testUpdateWithSelfReferencingColumn() {
        MerchantContextHolder.setMerchantId(100L);

        String sql = interceptor.update(
                "UPDATE yy_test_scoped SET stock = stock - ? WHERE id = ? AND stock >= ?");

        assertTrue(sql.contains("merchant_id = 100"), "扣库存的 UPDATE 必须带商户条件，实际: " + sql);
    }

    @Test
    public void testInsertOnConflictValuesParses() {
        MerchantContextHolder.setMerchantId(100L);

        // 非租户表的 ON CONFLICT：只要求能解析、不被改写（写入归属由仓储负责）
        String sql = interceptor.insert(
                "INSERT INTO yy_test_scoped (product_name, read_time) VALUES (?, CURRENT_TIMESTAMP) "
                        + "ON CONFLICT (message_id, identity_id) DO NOTHING");

        assertFalse(sql.contains("merchant_id = "), "insert 不追加 where 条件，实际: " + sql);
        assertTrue(sql.toUpperCase().contains("ON CONFLICT"), "ON CONFLICT 不能被改坏，实际: " + sql);
    }

    @Test
    public void testInsertOnConflictSelectParses() {
        MerchantContextHolder.setMerchantId(100L);

        String sql = interceptor.insert(
                "INSERT INTO yy_test_scoped (product_name, read_time) "
                        + "SELECT m.id, CURRENT_TIMESTAMP FROM yy_test_scoped m WHERE m.status = 1 "
                        + "ON CONFLICT (message_id, identity_id) DO NOTHING");

        assertTrue(sql.toUpperCase().contains("ON CONFLICT"), "ON CONFLICT ... SELECT 不能被改坏，实际: " + sql);
    }

    @Test
    public void testInsertIsNotFilledWithTenantColumn() {
        MerchantContextHolder.setMerchantId(100L);

        // 关闭了 insert 补列：漏设 merchantId 必须由数据库 NOT NULL 报错，而不是被静默改写成当前商户
        String sql = interceptor.insert(
                "INSERT INTO yy_test_scoped (product_name) VALUES (?)");

        assertFalse(sql.contains("merchant_id"), "插件不补租户列，实际: " + sql);
    }

    /**
     * 把基类的 protected 解析入口暴露出来（只做 SQL 文本 → 文本的改写，不碰执行器）
     */
    static class ExposedInterceptor extends TenantLineInnerInterceptor {

        ExposedInterceptor(MerchantTenantLineHandler handler) {
            super(handler);
        }

        String select(String sql) {
            return parserSingle(sql, null);
        }

        String update(String sql) {
            return parserMulti(sql, null);
        }

        String insert(String sql) {
            return parserMulti(sql, null);
        }
    }

    @Data
    @EqualsAndHashCode(callSuper = true)
    @TableName("yy_test_scoped")
    public static class ScopedTestDO extends LogicDeleteBaseDO implements MerchantScoped {
        private Long merchantId;
        private String productName;
    }
}

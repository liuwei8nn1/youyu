package com.youyu.framework.datasource.mybatis;

import com.youyu.framework.context.MerchantContextHolder;
import com.youyu.framework.context.UserContextHolder;
import org.apache.ibatis.reflection.MetaObject;
import org.apache.ibatis.reflection.SystemMetaObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 商户边界豁免（{@link MerchantScopeIgnore}）与 UPDATE 自动填充的配合
 * <p>
 * 豁免只管一条语句：WHERE 不加商户条件，UPDATE 也不再按上下文覆盖 SET 里的 {@code merchant_id}，
 * 否则跨商户更新会把别家的行过户到当前商户名下。豁免只作用于 UPDATE，INSERT 的归属仍由上下文决定。
 */
public class MerchantScopeIgnoreTest {

    private final MybatisPlusMetaObjectHandler handler = new MybatisPlusMetaObjectHandler();

    @BeforeAll
    static void initTableInfo() {
        com.baomidou.mybatisplus.core.MybatisConfiguration configuration =
                new com.baomidou.mybatisplus.core.MybatisConfiguration();
        org.apache.ibatis.builder.MapperBuilderAssistant assistant =
                new org.apache.ibatis.builder.MapperBuilderAssistant(configuration, "");
        assistant.setCurrentNamespace(IgnoredScopeEntity.class.getName());
        com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(assistant, IgnoredScopeEntity.class);
    }

    @AfterEach
    public void tearDown() {
        MerchantContextHolder.clear();
        UserContextHolder.clear();
    }

    @Test
    public void testUpdateInsideIgnoreKeepsExplicitMerchant() {
        MerchantContextHolder.setMerchantId(100L);

        IgnoredScopeEntity entity = new IgnoredScopeEntity();
        entity.setMerchantId(200L);
        MerchantScopeIgnore.call(() -> {
            handler.updateFill(metaObject(entity));
            return null;
        });

        assertEquals(200L, entity.getMerchantId(), "豁免内的 UPDATE 不能按当前商户 100 改写 SET 里的归属");
    }

    @Test
    public void testUpdateInsideIgnoreLeavesAbsentMerchantUntouched() {
        MerchantContextHolder.setMerchantId(100L);

        IgnoredScopeEntity entity = new IgnoredScopeEntity();
        MerchantScopeIgnore.call(() -> {
            handler.updateFill(metaObject(entity));
            return null;
        });

        assertNull(entity.getMerchantId(), "豁免内实体没带归属就不填，保持库里原归属");
    }

    @Test
    public void testInsertInsideIgnoreStillFillsMerchant() {
        MerchantContextHolder.setMerchantId(100L);

        IgnoredScopeEntity entity = new IgnoredScopeEntity();
        MerchantScopeIgnore.call(() -> {
            handler.insertFill(metaObject(entity));
            return null;
        });

        assertEquals(100L, entity.getMerchantId(), "豁免只跳过 UPDATE 的 SET，INSERT 的归属仍按上下文写入");
    }

    @Test
    public void testIgnoreStateRestoredAfterCallAndException() {
        MerchantContextHolder.setMerchantId(100L);
        assertFalse(MerchantScopeIgnore.isIgnoring());

        MerchantScopeIgnore.call(() -> {
            assertTrue(MerchantScopeIgnore.isIgnoring());
            return null;
        });
        assertFalse(MerchantScopeIgnore.isIgnoring(), "退出豁免后标记必须清除");

        assertThrows(IllegalStateException.class, () -> MerchantScopeIgnore.call(() -> {
            throw new IllegalStateException("boom");
        }));
        assertFalse(MerchantScopeIgnore.isIgnoring(), "异常退出也要清除标记，不能漏到线程池下一个任务");

        IgnoredScopeEntity entity = new IgnoredScopeEntity();
        entity.setMerchantId(200L);
        handler.updateFill(metaObject(entity));
        assertEquals(100L, entity.getMerchantId(), "退出豁免后恢复正常的归属强制覆盖");
    }

    @Test
    public void testNestedIgnoreRemainsActiveUntilOutermostExit() {
        MerchantScopeIgnore.call(() -> {
            MerchantScopeIgnore.call(() -> null);
            assertTrue(MerchantScopeIgnore.isIgnoring(), "内层退出后外层豁免仍然生效");
            return null;
        });
        assertFalse(MerchantScopeIgnore.isIgnoring());
    }

    private static MetaObject metaObject(Object entity) {
        return SystemMetaObject.forObject(entity);
    }

    @lombok.Data
    @lombok.EqualsAndHashCode(callSuper = true)
    @com.baomidou.mybatisplus.annotation.TableName("yy_test_scope_ignore")
    public static class IgnoredScopeEntity extends BaseDO implements MerchantScoped {
        @com.baomidou.mybatisplus.annotation.TableField(
                fill = com.baomidou.mybatisplus.annotation.FieldFill.INSERT_UPDATE)
        private Long merchantId;
    }
}

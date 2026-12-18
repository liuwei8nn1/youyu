package com.youyu.framework.datasource.mybatis;

import com.youyu.framework.context.MerchantContextHolder;
import com.youyu.framework.context.UserContextHolder;
import org.apache.ibatis.reflection.MetaObject;
import org.apache.ibatis.reflection.SystemMetaObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 商户归属自动填充测试
 * <p>
 * 锁住「写入归属的唯一落点」：
 * <ul>
 *     <li>插入：没有商户归属直接抛；商户员工强制归到本商户（伪造值被覆盖）；平台保留显式值、没给算 {@code 0}；</li>
 *     <li>更新：商户员工强制写回本商户（防过户）；没有商户归属不填也不抛，平台也不按上下文补 {@code 0}。</li>
 * </ul>
 */
public class MybatisPlusMetaObjectHandlerTest {

    private final MybatisPlusMetaObjectHandler handler = new MybatisPlusMetaObjectHandler();

    @BeforeAll
    static void initTableInfo() {
        register(ScopedEntity.class);
        register(PlainEntity.class);
        register(VersionedEntity.class);
    }

    @AfterEach
    public void tearDown() {
        MerchantContextHolder.clear();
        UserContextHolder.clear();
    }

    // ==================== 插入 ====================

    @Test
    public void testInsertFillsCurrentMerchantForStaff() {
        MerchantContextHolder.setMerchantId(100L);

        ScopedEntity entity = new ScopedEntity();
        handler.insertFill(metaObject(entity));

        assertEquals(100L, entity.getMerchantId(), "商户员工落库必须归到本商户");
    }

    @Test
    public void testInsertOverwritesForgedMerchantForStaff() {
        MerchantContextHolder.setMerchantId(100L);

        ScopedEntity entity = new ScopedEntity();
        entity.setMerchantId(200L);
        handler.insertFill(metaObject(entity));

        assertEquals(100L, entity.getMerchantId(), "伪造的 merchantId 必须被覆盖，否则商户员工能把数据建到别家名下");
    }

    @Test
    public void testInsertDefaultsToPlatformWhenAbsent() {
        MerchantContextHolder.setMerchantId(MerchantContextHolder.PLATFORM_MERCHANT_ID);

        ScopedEntity entity = new ScopedEntity();
        handler.insertFill(metaObject(entity));

        assertEquals(0L, entity.getMerchantId(), "平台没指定商户时按平台自有数据落库");
    }

    @Test
    public void testInsertKeepsExplicitMerchantForPlatform() {
        MerchantContextHolder.setMerchantId(MerchantContextHolder.PLATFORM_MERCHANT_ID);

        ScopedEntity entity = new ScopedEntity();
        entity.setMerchantId(200L);
        handler.insertFill(metaObject(entity));

        assertEquals(200L, entity.getMerchantId(), "平台保留业务显式指定的商户（开通商户时给新商户建默认组织）");
    }

    @Test
    public void testInsertWithoutMerchantFailsClosed() {
        ScopedEntity entity = new ScopedEntity();

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> handler.insertFill(metaObject(entity)));
        assertEquals(true, ex.getMessage().contains("ScopedEntity"), "异常信息要带实体名，便于定位漏加上下文的入口");
    }

    @Test
    public void testInsertIgnoresNonScopedEntity() {
        MerchantContextHolder.setMerchantId(100L);

        PlainEntity entity = new PlainEntity();
        handler.insertFill(metaObject(entity));
    }

    @Test
    public void testInsertFillsVersionZero() {
        VersionedEntity entity = new VersionedEntity();
        handler.insertFill(metaObject(entity));

        assertEquals(0, entity.getVersion(),
                "乐观锁版本号必须在插入时落 0：留 null 会让同一次请求内紧接着的 updateById 跳过版本条件");
    }

    // ==================== 更新 ====================

    @Test
    public void testUpdateForcesCurrentMerchantForStaff() {
        MerchantContextHolder.setMerchantId(100L);

        ScopedEntity entity = new ScopedEntity();
        entity.setMerchantId(200L);
        handler.updateFill(metaObject(entity));

        assertEquals(100L, entity.getMerchantId(), "更新时 SET 里的 merchant_id 也必须纠正，否则能把本商户的行过户给别家");
    }

    @Test
    public void testUpdateWithoutMerchantLeavesValueUntouched() {
        // 顾客的条件更新（按主键 + 状态）归属由应用层判定，上下文里没有商户号时不动实体的值
        ScopedEntity entity = new ScopedEntity();
        handler.updateFill(metaObject(entity));

        assertNull(entity.getMerchantId());
    }

    @Test
    public void testUpdateDoesNotBackfillPlatformMerchantWhenAbsent() {
        // 平台作用域下更新也不按上下文补 0：归属必须来自数据库里的真实行（逻辑删除等操作要带实体执行）
        MerchantContextHolder.setMerchantId(MerchantContextHolder.PLATFORM_MERCHANT_ID);

        ScopedEntity entity = new ScopedEntity();
        handler.updateFill(metaObject(entity));

        assertNull(entity.getMerchantId(), "平台更新 / 逻辑删除的填充实体没带商户号时不能硬补 0");
    }

    // ==================== 辅助 ====================

    private static MetaObject metaObject(Object entity) {
        return SystemMetaObject.forObject(entity);
    }

    private static void register(Class<?> entityClass) {
        com.baomidou.mybatisplus.core.MybatisConfiguration configuration =
                new com.baomidou.mybatisplus.core.MybatisConfiguration();
        org.apache.ibatis.builder.MapperBuilderAssistant assistant =
                new org.apache.ibatis.builder.MapperBuilderAssistant(configuration, "");
        assistant.setCurrentNamespace(entityClass.getName());
        com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(assistant, entityClass);
    }

    // ==================== 测试夹具 ====================

    @lombok.Data
    @lombok.EqualsAndHashCode(callSuper = true)
    @com.baomidou.mybatisplus.annotation.TableName("yy_test_handler_scoped")
    public static class ScopedEntity extends BaseDO implements MerchantScoped {
        @com.baomidou.mybatisplus.annotation.TableField(
                fill = com.baomidou.mybatisplus.annotation.FieldFill.INSERT_UPDATE)
        private Long merchantId;
    }

    @lombok.Data
    @lombok.EqualsAndHashCode(callSuper = true)
    @com.baomidou.mybatisplus.annotation.TableName("yy_test_handler_plain")
    public static class PlainEntity extends BaseDO {
        private String name;
    }

    @lombok.Data
    @lombok.EqualsAndHashCode(callSuper = true)
    @com.baomidou.mybatisplus.annotation.TableName("yy_test_handler_versioned")
    public static class VersionedEntity extends BaseDO {
        @com.baomidou.mybatisplus.annotation.Version
        @com.baomidou.mybatisplus.annotation.TableField(
                fill = com.baomidou.mybatisplus.annotation.FieldFill.INSERT)
        private Integer version;
    }
}

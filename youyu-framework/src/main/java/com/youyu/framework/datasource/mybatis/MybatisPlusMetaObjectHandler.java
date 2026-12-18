package com.youyu.framework.datasource.mybatis;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import com.youyu.framework.context.MerchantContextHolder;
import com.youyu.framework.context.UserContextHolder;
import org.apache.ibatis.reflection.MetaObject;
import org.springframework.stereotype.Component;

/**
 * MyBatis-Plus 自动填充处理器
 * <p>
 * 负责两类字段：
 * <ol>
 *   <li>{@code create_time} / {@code update_time} / {@code create_by} / {@code update_by}，以及乐观锁的 {@code version}；</li>
 *   <li>{@link MerchantScoped} 实体的 {@code merchantId}——写入归属的唯一落点。</li>
 * </ol>
 * <b>为什么归属放在这里</b>：租户插件只能改 SQL 语法树，实体里已经带了伪造的 {@code merchant_id}
 * 时它无从覆盖（官方 {@code ignoreInsert} 的语义只是「列里没有就补一列」）。自动填充发生在 SQL 生成前，
 * 能直接把实体的值改对，插入和更新都覆盖得到。
 * <p>
 * <b>前提</b>：实现类的 {@code merchantId} 字段必须标 {@code @TableField(fill = FieldFill.INSERT_UPDATE)}，
 * 否则 MyBatis-Plus 不会为本实体触发填充（{@code TableInfo.isWithInsertFill()} 为 false 时直接跳过）。
 */
@Component
public class MybatisPlusMetaObjectHandler implements MetaObjectHandler {

    /**
     * 插入时自动填充
     */
    @Override
    public void insertFill(MetaObject metaObject) {
        // 如果 createTime 为空，则自动填充
        if (metaObject.getValue("createTime") == null) {
            this.strictInsertFill(metaObject, "createTime", LocalDateTime.class, LocalDateTime.now());
        }
        // 如果 updateTime 为空，则自动填充
        if (metaObject.getValue("updateTime") == null) {
            this.strictInsertFill(metaObject, "updateTime", LocalDateTime.class, LocalDateTime.now());
        }
        final Long userId = UserContextHolder.getUserId();
        if (userId != null) {
            this.strictInsertFill(metaObject, "createBy", Long.class, userId);
            this.strictInsertFill(metaObject, "updateBy", Long.class, userId);
        }
        // 乐观锁版本号：插入时必须落 0。留 null 的话，同一次请求内紧接着的 updateById
        // 会因为「版本值为空」跳过版本条件，等于这张表没上锁（只对声明了 version 字段的实体生效）
        this.strictInsertFill(metaObject, "version", Integer.class, 0);
        fillMerchantId(metaObject, true);
    }

    /**
     * 更新时自动填充
     */
    @Override
    public void updateFill(MetaObject metaObject) {
        // 数据库不再有 ON UPDATE CURRENT_TIMESTAMP：更新时必须强制覆盖 updateTime（strictUpdateFill 只在空值时填，
        // 从库里查出的实体自带旧 updateTime，会漏刷）；updateBy 仅在当前有登录用户时覆盖，后台任务保留原值
        this.setFieldValByName("updateTime", LocalDateTime.now(), metaObject);
        final Long userId = UserContextHolder.getUserId();
        if (userId != null) {
            this.setFieldValByName("updateBy", userId, metaObject);
        }
        fillMerchantId(metaObject, false);
    }

    /**
     * 纠正商户归属
     * <p>
     * <b>插入</b>：租户表落库必须能回答「这条数据属于谁」，没有商户归属直接抛异常。
     * 商户员工强制归到本商户（防越权建到别家）；平台自营（{@code 0}）保留显式值、没给就算 {@code 0}。
     * <p>
     * <b>更新</b>：商户员工强制写回本商户，堵住「把本商户的行过户给别家」——WHERE 上的
     * {@code merchant_id} 只保证改得到，挡不住 SET 里的结果值被改写。没有商户归属时不填也不抛：
     * 顾客的条件更新（按主键 + 状态）本来就由应用层判归属，归属不从上下文来。
     * <b>豁免例外</b>：处于 {@link MerchantScopeIgnore#call} 内时 WHERE 已无边界，这里也跳过自动填充，
     * 保留实体自身值（不带就不写、保持原归属；显式带了就按显式值写），否则跨商户更新会把别家的行过户到当前商户。
     */
    private void fillMerchantId(MetaObject metaObject, boolean insert) {
        if (!(metaObject.getOriginalObject() instanceof MerchantScoped scoped)) {
            return;
        }
        if (!insert && MerchantScopeIgnore.isIgnoring()) {
            return;
        }
        final Long current = MerchantContextHolder.currentMerchantId();
        if (current == null) {
            if (insert) {
                throw new IllegalStateException(
                        "租户表插入时没有商户归属（entity: " + scoped.getClass().getSimpleName() + "）。"
                                + (MerchantContextHolder.isCrossMerchant()
                                ? "跨商户作用域（runWithoutTenantScope）里不能写入——先确定这条数据归谁，"
                                + "再用 MerchantContextHolder.runAsMerchant(merchantId, ...) 声明代表哪个商户落库。"
                                : "异步入口请用 MerchantContextHolder.runAsMerchant(merchantId, ...) 声明代表哪个商户。"));
            }
            return;
        }
        if (current == MerchantContextHolder.PLATFORM_MERCHANT_ID) {
            if (insert && scoped.getMerchantId() == null) {
                // 平台创建的数据归平台（与建表规范 NOT NULL DEFAULT 0 一致）
                scoped.setMerchantId(MerchantContextHolder.PLATFORM_MERCHANT_ID);
            }
            // 保留业务显式指定的商户：唯一用途是「开通商户」——平台在 0 号边界下为新商户建
            // 默认部门/岗位/主账号。业务数据（商品/订单/活动）不接受这种写法，写入归属恒等于登录身份
            return;
        }
        scoped.setMerchantId(current);
    }
}

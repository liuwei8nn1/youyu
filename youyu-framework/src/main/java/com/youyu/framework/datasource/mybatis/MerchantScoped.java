package com.youyu.framework.datasource.mybatis;

/**
 * 商户归属标记接口
 * <p>
 * 数据归属于某个商户的实体（商品、订单、员工、部门……）需要实现本接口。
 * <p>
 * 约定：{@code merchantId == 0} 表示平台自有的数据（如平台员工、平台部门）；
 * {@code merchantId == null} 仅表示「没有商户归属」（C 端顾客、无登录上下文的异步线程），
 * 业务表中的 merchant_id 列是 {@code NOT NULL DEFAULT 0}，正常不会有 null。
 * <p>
 * <b>实现本接口就等于声明「这是一张租户表」</b>，两条规则随之生效，都不需要业务代码参与：
 * <ul>
 *   <li>读/改/删：{@link MerchantTenantLineHandler} 在 SQL 层追加 {@code merchant_id} 条件，
 *       没有商户归属的线程直接抛异常；</li>
 *   <li>写：{@code MybatisPlusMetaObjectHandler} 把 {@code merchantId} 纠正为当前商户，
 *       商户员工无法把数据写到别家名下（所以实现类的 {@code merchantId} 字段要标
 *       {@code @TableField(fill = FieldFill.INSERT_UPDATE)}，否则 MyBatis-Plus 不会触发自动填充）。</li>
 * </ul>
 * <p>
 * <b>有 merchant_id 列但不做隔离的表不要实现本接口</b>（如 {@code yy_sys_role}：
 * 平台要维护所有商户的角色，与「0 = 看全量」正好相反）。
 *
 * @author LiuWei
 * @since 2026/9/28
 */
public interface MerchantScoped {

    /** 商户ID字段名 */
    String MERCHANT_ID = "merchant_id";

    /** 平台商户ID（平台自身是 0 号特殊商户） */
    long PLATFORM_MERCHANT_ID = 0L;

    /** 所属商户ID，0 表示平台自有数据 */
    Long getMerchantId();

    void setMerchantId(Long merchantId);
}

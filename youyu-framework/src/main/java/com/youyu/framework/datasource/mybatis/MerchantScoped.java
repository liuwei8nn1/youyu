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
 * 实现本接口的实体，其 Repository 应继承
 * {@link MerchantScopedRepositoryImpl}，由基类强制注入商户过滤条件，
 * 业务子类无法绕过。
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

package com.youyu.framework.datasource.mybatis;

/**
 * 商户归属标记接口
 * <p>
 * 数据归属于某个商户的实体（商品、订单、员工、部门……）需要实现本接口。
 * <p>
 * 约定：{@code merchantId == null} 表示平台自有的数据（如平台员工、平台部门）。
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

    /** 所属商户ID，null 表示平台自有数据 */
    Long getMerchantId();

    void setMerchantId(Long merchantId);
}

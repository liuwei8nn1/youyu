package com.youyu.product.api.constant;

import com.youyu.common.constant.BaseI18nKey;

/**
 * product 领域国际化键值常量
 */
public class ProductI18nKey extends BaseI18nKey {

    // ==================== 商品 ====================
    /** 商品不存在 */
    public static final String PRODUCT_NOT_FOUND = "product.not.found";
    /** 库存不足 */
    public static final String PRODUCT_STOCK_INSUFFICIENT = "product.stock.insufficient";
    /** 库存扣减失败（并发冲突） */
    public static final String PRODUCT_STOCK_DEDUCT_FAILED = "product.stock.deduct.failed";
    /** 商品必须归属于某个商户 */
    public static final String PRODUCT_MERCHANT_REQUIRED = "product.merchant.required";
    /** 总台按商户查询时商户ID无效 */
    public static final String PRODUCT_MERCHANT_ID_INVALID = "product.merchant.id.invalid";
    /** 商品已删除 */
    public static final String PRODUCT_DELETED = "product.deleted";
    /** 商品未上架 */
    public static final String PRODUCT_NOT_ON_SHELF = "product.not.on.shelf";
    /** 商品名称不能为空 */
    public static final String PRODUCT_NAME_REQUIRED = "product.name.required";
    /** 商品价格必须大于0 */
    public static final String PRODUCT_PRICE_POSITIVE = "product.price.positive";
    /** 商品库存不能为负数 */
    public static final String PRODUCT_STOCK_NON_NEGATIVE = "product.stock.non.negative";
    /** 商品已在上架状态 */
    public static final String PRODUCT_ALREADY_ON_SHELF = "product.already.on.shelf";
    /** 商品已在下架状态 */
    public static final String PRODUCT_ALREADY_OFF_SHELF = "product.already.off.shelf";
    /** 商品ID无效 */
    public static final String PRODUCT_ID_INVALID = "product.id.invalid";
    /** 商品还有未完成订单，不允许删除 */
    public static final String PRODUCT_HAS_UNFINISHED_ORDERS = "product.has.unfinished.orders";
    /** 订单服务不可用，无法校验未完成订单 */
    public static final String PRODUCT_ORDER_SERVICE_UNAVAILABLE = "product.order.service.unavailable";

    // ==================== 分类 ====================
    /** 父分类ID必须大于0 */
    public static final String CATEGORY_PARENT_ID_POSITIVE = "category.parent.id.positive";
    /** 子分类层级必须大于1 */
    public static final String CATEGORY_CHILD_LEVEL_MIN = "category.child.level.min";
    /** 分类名称不能为空 */
    public static final String CATEGORY_NAME_REQUIRED = "category.name.required";
    /** 分类层级必须大于等于1 */
    public static final String CATEGORY_LEVEL_MIN = "category.level.min";
    /** 排序号不能为负数 */
    public static final String CATEGORY_SORT_NON_NEGATIVE = "category.sort.non.negative";
    /** 分类已处于启用状态 */
    public static final String CATEGORY_ALREADY_ENABLED = "category.already.enabled";
    /** 分类已处于禁用状态 */
    public static final String CATEGORY_ALREADY_DISABLED = "category.already.disabled";
    /** 子分类不能为空 */
    public static final String CATEGORY_CHILDREN_EMPTY = "category.children.empty";
    /** 子分类的父ID与当前分类ID不匹配 */
    public static final String CATEGORY_CHILD_PARENT_MISMATCH = "category.child.parent.mismatch";
    /** 子分类ID不能为空 */
    public static final String CATEGORY_CHILD_ID_REQUIRED = "category.child.id.required";

    // ==================== 价格与库存 ====================
    /** 原价不能为空 */
    public static final String PRICE_OLD_REQUIRED = "price.old.required";
    /** 新价格不能为空 */
    public static final String PRICE_NEW_REQUIRED = "price.new.required";
    /** 库存变化量不能为0 */
    public static final String STOCK_FLOW_CHANGE_NON_ZERO = "stock.flow.change.non.zero";

}

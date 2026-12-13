package com.youyu.order.api.constant;

import com.youyu.common.constant.BaseI18nKey;

/**
 * order 领域国际化键值常量
 */
public class OrderI18nKey extends BaseI18nKey {

    // ==================== 订单校验 ====================
    /** 用户ID无效 */
    public static final String ORDER_USER_ID_INVALID = "order.user.id.invalid";
    /** 用户ID不能为空 */
    public static final String ORDER_USER_ID_REQUIRED = "order.user.id.required";
    /** 商品ID无效 */
    public static final String ORDER_PRODUCT_ID_INVALID = "order.product.id.invalid";
    /** 商品ID不能为空 */
    public static final String ORDER_PRODUCT_ID_REQUIRED = "order.product.id.required";
    /** 购买数量必须大于0 */
    public static final String ORDER_QUANTITY_POSITIVE = "order.quantity.positive";
    /** 订单数量必须大于0 */
    public static final String ORDER_QUANTITY_INVALID = "order.quantity.invalid";
    /** 订单金额必须大于0 */
    public static final String ORDER_AMOUNT_POSITIVE = "order.amount.positive";
    /** 订单金额不能为负数 */
    public static final String ORDER_AMOUNT_NON_NEGATIVE = "order.amount.non.negative";
    /** 订单类型无效 */
    public static final String ORDER_TYPE_INVALID = "order.type.invalid";
    /** 秒杀订单必须关联活动ID */
    public static final String ORDER_SECKILL_ACTIVITY_REQUIRED = "order.seckill.activity.required";
    /** 总台按商户查询时商户ID无效 */
    public static final String ORDER_MERCHANT_ID_INVALID = "order.merchant.id.invalid";

    // ==================== 订单状态 ====================
    /** 只有待支付订单才能取消 */
    public static final String ORDER_CANCEL_PENDING_ONLY = "order.cancel.pending.only";
    /** 只有待支付订单才能支付 */
    public static final String ORDER_PAY_PENDING_ONLY = "order.pay.pending.only";
    /** 只有待支付订单才能标记为超时 */
    public static final String ORDER_TIMEOUT_PENDING_ONLY = "order.timeout.pending.only";

    // ==================== 收货地址 ====================
    /** 请选择收货地址 */
    public static final String ORDER_ADDRESS_REQUIRED = "order.address.required";
    /** 收货人姓名不能为空 */
    public static final String ORDER_RECEIVER_REQUIRED = "order.receiver.required";
    /** 收货人手机号格式不正确 */
    public static final String ORDER_RECEIVER_PHONE_INVALID = "order.receiver.phone.invalid";
    /** 省份不能为空 */
    public static final String ORDER_PROVINCE_REQUIRED = "order.province.required";
    /** 城市不能为空 */
    public static final String ORDER_CITY_REQUIRED = "order.city.required";
    /** 区县不能为空 */
    public static final String ORDER_DISTRICT_REQUIRED = "order.district.required";
    /** 详细地址不能为空 */
    public static final String ORDER_DETAIL_REQUIRED = "order.detail.required";

    // ==================== 外部调用 ====================
    /** 商品不存在 */
    public static final String ORDER_PRODUCT_NOT_FOUND = "order.product.not.found";
    /** 所选地址不存在或不属于当前用户 */
    public static final String ORDER_ADDRESS_NOT_FOUND = "order.address.not.found";
    /** 商品库存不足 / 扣减失败 */
    public static final String ORDER_STOCK_INSUFFICIENT = "order.stock.insufficient";
    /** 订单不存在 */
    public static final String ORDER_NOT_FOUND = "order.not.found";
    /** 订单不存在或无权查看（「不存在」与「无权」必须同一句，防止枚举订单是否存在） */
    public static final String ORDER_NOT_VISIBLE = "order.not.visible";

    // ==================== 支付 ====================
    /** 模拟支付失败：订单号尾数为偶数 */
    public static final String ORDER_PAY_MOCK_FAILED = "order.pay.mock.failed";
    /** 订单已取消，无法支付 */
    public static final String ORDER_PAY_CANCELLED = "order.pay.cancelled";
    /** 订单已超时，无法支付 */
    public static final String ORDER_PAY_EXPIRED = "order.pay.expired";

}

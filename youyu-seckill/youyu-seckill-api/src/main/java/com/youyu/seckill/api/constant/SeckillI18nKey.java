package com.youyu.seckill.api.constant;

import com.youyu.common.constant.BaseI18nKey;

/**
 * seckill 领域国际化键值常量
 */
public class SeckillI18nKey extends BaseI18nKey {

    // ==================== 活动管理 ====================
    /** 创建秒杀活动失败 */
    public static final String SECKILL_CREATE_FAILED = "seckill.create.failed";
    /** 更新秒杀活动失败 */
    public static final String SECKILL_UPDATE_FAILED = "seckill.update.failed";
    /** 删除秒杀活动失败 */
    public static final String SECKILL_DELETE_FAILED = "seckill.delete.failed";
    /** 秒杀活动不存在 */
    public static final String SECKILL_ACTIVITY_NOT_FOUND = "seckill.activity.not.found";
    /** 活动ID无效 */
    public static final String SECKILL_ACTIVITY_ID_INVALID = "seckill.activity.id.invalid";
    /** 更新活动时活动ID不能为空 */
    public static final String SECKILL_ACTIVITY_ID_REQUIRED = "seckill.activity.id.required";
    /** 该商品已配置秒杀活动 */
    public static final String SECKILL_ACTIVITY_PRODUCT_EXISTS = "seckill.activity.product.exists";
    /** 活动已开始，商品/秒杀价/开始时间/限购不可修改 */
    public static final String SECKILL_ACTIVITY_STARTED_LOCKED = "seckill.activity.started.locked";
    /** 活动已开始，库存只能增加不能减少 */
    public static final String SECKILL_ACTIVITY_STOCK_DECREASE_LOCKED = "seckill.activity.stock.decrease.locked";

    // ==================== 活动校验 ====================
    /** 所属商户ID无效 */
    public static final String SECKILL_MERCHANT_ID_INVALID = "seckill.merchant.id.invalid";
    /** 商品不存在 */
    public static final String SECKILL_PRODUCT_NOT_FOUND = "seckill.product.not.found";
    /** 不能给其他商户的商品配置秒杀活动 */
    public static final String SECKILL_PRODUCT_NOT_OWNED = "seckill.product.not.owned";
    /** 商品ID无效 */
    public static final String SECKILL_PRODUCT_ID_INVALID = "seckill.product.id.invalid";
    /** 开始时间不能为空 */
    public static final String SECKILL_START_TIME_REQUIRED = "seckill.start.time.required";
    /** 结束时间不能为空 */
    public static final String SECKILL_END_TIME_REQUIRED = "seckill.end.time.required";
    /** 开始时间不能晚于结束时间 */
    public static final String SECKILL_TIME_ORDER_INVALID = "seckill.time.order.invalid";
    /** 库存必须大于0 */
    public static final String SECKILL_STOCK_POSITIVE = "seckill.stock.positive";
    /** 每人限购数量必须大于0 */
    public static final String SECKILL_LIMIT_POSITIVE = "seckill.limit.positive";
    /** 秒杀价格必须大于0 */
    public static final String SECKILL_PRICE_POSITIVE = "seckill.price.positive";
    /** 秒杀活动价格未配置 */
    public static final String SECKILL_PRICE_NOT_CONFIGURED = "seckill.price.not.configured";

    // ==================== 秒杀执行 ====================
    /** 购买数量必须大于0 */
    public static final String SECKILL_QUANTITY_POSITIVE = "seckill.quantity.positive";
    /** 请选择收货地址 */
    public static final String SECKILL_ADDRESS_REQUIRED = "seckill.address.required";
    /** 所选地址不存在或不属于当前用户 */
    public static final String SECKILL_ADDRESS_NOT_FOUND = "seckill.address.not.found";
    /** 排队中，请稍后查询结果 */
    public static final String SECKILL_QUEUED = "seckill.queued";
    /** 秒杀活动已结束 */
    public static final String SECKILL_ENDED = "seckill.ended";
    /** 秒杀活动未开始 */
    public static final String SECKILL_NOT_STARTED = "seckill.not.started";
    /** 秒杀失败，库存不足 */
    public static final String SECKILL_STOCK_INSUFFICIENT = "seckill.stock.insufficient";
    /** 已达限购数量 */
    public static final String SECKILL_LIMIT_EXCEEDED = "seckill.limit.exceeded";
    /** 用户ID格式错误 */
    public static final String SECKILL_USER_ID_FORMAT_INVALID = "seckill.user.id.format.invalid";
    /** 操作过于频繁 */
    public static final String SECKILL_FREQUENCY_LIMIT = "seckill.frequency.limit";
    /** 系统繁忙，请稍后重试 */
    public static final String SECKILL_SYSTEM_BUSY = "seckill.system.busy";

}

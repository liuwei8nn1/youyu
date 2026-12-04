package com.youyu.seckill.constant;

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

    // ==================== 活动校验 ====================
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

}

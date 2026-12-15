package com.youyu.seckill.api.constant;

import com.youyu.common.exception.ErrorCode;
import com.youyu.common.exception.Fault;

/**
 * seckill 域专属错误码（码段 5xx）。
 * <p>
 * 只放秒杀域里前端需要单独识别的失败（活动时间窗、限购）。跨服务同语义的失败复用
 * {@link com.youyu.common.exception.GenericErrorCode}：数据不存在 → {@code RESOURCE_NOT_FOUND}，
 * 库存不足 → {@code STOCK_INSUFFICIENT}，已存在 → {@code RESOURCE_ALREADY_EXISTS}，
 * 当前状态不允许 → {@code STATE_NOT_ALLOWED}，具体提示用 {@code withKey(code, key)} 覆盖文案。
 */
public enum SeckillErrorCode implements ErrorCode {

    /** 秒杀活动未开始 */
    SECKILL_NOT_STARTED("409501", SeckillI18nKey.SECKILL_NOT_STARTED, Fault.BUSINESS),

    /** 秒杀活动已结束 */
    SECKILL_ENDED("409502", SeckillI18nKey.SECKILL_ENDED, Fault.BUSINESS),

    /** 已达每人限购数量 */
    SECKILL_LIMIT_EXCEEDED("409503", SeckillI18nKey.SECKILL_LIMIT_EXCEEDED, Fault.BUSINESS),
    ;

    private final String code;
    private final String msgKey;
    private final Fault fault;

    SeckillErrorCode(String code, String msgKey, Fault fault) {
        this.code = code;
        this.msgKey = msgKey;
        this.fault = fault;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String msgKey() {
        return msgKey;
    }

    @Override
    public Fault fault() {
        return fault;
    }
}
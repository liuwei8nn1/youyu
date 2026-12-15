package com.youyu.order.api.constant;

import com.youyu.common.exception.ErrorCode;
import com.youyu.common.exception.Fault;

/**
 * order 域专属错误码（码段 4xx）。
 * <p>
 * 只放订单域里前端需要单独识别的失败（支付时的终态拒绝）。跨服务同语义的失败复用
 * {@link com.youyu.common.exception.GenericErrorCode}：数据不存在 → {@code RESOURCE_NOT_FOUND}，
 * 库存不足 → {@code STOCK_INSUFFICIENT}，当前状态不允许 → {@code STATE_NOT_ALLOWED}，
 * 具体提示用 {@code withKey(code, key)} 覆盖文案。
 */
public enum OrderErrorCode implements ErrorCode {

    /** 订单已取消，无法支付 */
    ORDER_PAY_CANCELLED("409401", OrderI18nKey.ORDER_PAY_CANCELLED, Fault.BUSINESS),

    /** 订单已超时，无法支付 */
    ORDER_PAY_EXPIRED("409402", OrderI18nKey.ORDER_PAY_EXPIRED, Fault.BUSINESS),
    ;

    private final String code;
    private final String msgKey;
    private final Fault fault;

    OrderErrorCode(String code, String msgKey, Fault fault) {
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
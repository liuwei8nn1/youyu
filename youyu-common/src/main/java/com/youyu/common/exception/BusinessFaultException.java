package com.youyu.common.exception;

import com.youyu.common.model.Result;

/**
 * 业务规则拒绝：服务端状态不满足（库存不足、状态不允许、编码重复、额度不够）。
 * <p>
 * 对应 <b>HTTP 200 + 业务码</b>。这类失败是业务在正常运转，不是 HTTP 层的错误：
 * 提升成 4xx 会让 4xx 面板变成大杂烩，并把正常业务流量推高错误率、触发告警。
 * <p>
 * 默认 code 是 400001（「规则没满足」的兜底语义，与参数错误的 400 区分开）；
 * 429 限流、409001 并发冲突这类有标准语义的码必须用 {@link #ofCode} 显式给，
 * 否则进不了 {@code youyu_api_business_errors_total{code}} 的下钻。
 */
public class BusinessFaultException extends YouyuException {

    private BusinessFaultException(ErrorSpec spec) {
        super(spec);
    }

    /** 业务规则拒绝，body code 固定 400001 */
    public static BusinessFaultException of(String msgKey, Object... args) {
        return new BusinessFaultException(ErrorSpec.business(msgKey, args));
    }

    /** 业务规则拒绝，显式业务码（429 / 409001 / 403003 ...） */
    public static BusinessFaultException ofCode(String code, String msgKey, Object... args) {
        return new BusinessFaultException(ErrorSpec.of(Fault.BUSINESS, code, msgKey, args));
    }

    /** 附加结构化数据（如 429 的 {@code retryAfterSeconds}），前端据 {@code ext} 起倒计时 */
    public BusinessFaultException withExt(Object ext) {
        return new BusinessFaultException(spec().withExt(ext));
    }
}

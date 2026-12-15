package com.youyu.common.exception;


/**
 * 业务规则拒绝：服务端状态不满足（库存不足、状态不允许、编码重复、额度不够）。
 * <p>
 * 对应 <b>HTTP 200 + 业务码</b>。这类失败是业务在正常运转，不是 HTTP 层的错误：
 * 提升成 4xx 会让 4xx 面板变成大杂烩，并把正常业务流量推高错误率、触发告警。
 * <p>
 * 三个工厂的分工：
 * <ul>
 *   <li>{@link #of(String, Object...)} —— 通用业务码 400001，文案用调用点的 key。
 *       这是绝大多数调用点的形态；</li>
 *   <li>{@link #of(ErrorCode, Object...)} —— 码和文案都来自码表，适合语义固定的错误；</li>
 *   <li>{@link #withKey(ErrorCode, String, Object...)} —— 码来自码表，文案用调用点的 key，
 *       用于 409001 / 403003 / 401003 这类「同码不同上下文」。别用同码造第二个枚举值。</li>
 * </ul>
 * <p>
 * 只接受 {@code fault == Fault.BUSINESS} 的码；传了其他归属的码（如 {@code UNAUTHORIZED}）
 * 属于写错异常类，直接抛 {@link IllegalArgumentException}（编程错误 → 500），不会静默产出 401 状态。
 */
public class BusinessFaultException extends YouyuException {

    private BusinessFaultException(ErrorSpec spec) {
        super(spec);
    }

    /** 业务规则拒绝，body code 固定 400001，文案用调用点的 key */
    public static BusinessFaultException of(String msgKey, Object... args) {
        return new BusinessFaultException(ErrorSpec.withKey(GenericErrorCode.BUSINESS_FAILED, msgKey, args));
    }

    /** 业务规则拒绝，码与文案都由码表给 */
    public static BusinessFaultException of(ErrorCode errorCode, Object... args) {
        return new BusinessFaultException(ErrorSpec.ofChecked(errorCode, Fault.BUSINESS, args));
    }

    /** 业务规则拒绝，码由码表给，文案用调用点的 key（409001 / 403003 / 401003 ...） */
    public static BusinessFaultException withKey(ErrorCode errorCode, String msgKey, Object... args) {
        return new BusinessFaultException(ErrorSpec.withKeyChecked(errorCode, Fault.BUSINESS, msgKey, args));
    }

    /** 附加结构化数据（如 429 的 {@code retryAfterSeconds}），前端据 {@code ext} 起倒计时 */
    public BusinessFaultException withExt(Object ext) {
        return new BusinessFaultException(spec().withExt(ext));
    }
}
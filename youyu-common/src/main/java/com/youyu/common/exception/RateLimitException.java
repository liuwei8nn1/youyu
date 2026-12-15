package com.youyu.common.exception;


/**
 * 触发限流 / 防抖：对应 <b>HTTP 429</b>。
 * <p>
 * 独立成类而不复用 {@link BusinessFaultException#withKey(ErrorCode, String, Object...)}：429 是唯一
 * 一个「有真实状态码、又要带 {@code ext}」的场景，前端靠状态码就能统一重试，不该再让它落进 200 的池子。
 * <p>
 * 只接受 {@code fault == Fault.RATE_LIMIT} 的码。
 */
public class RateLimitException extends YouyuException {

    private RateLimitException(ErrorSpec spec) {
        super(spec);
    }

    /** 限流，body code 固定 429，文案用调用点的 key */
    public static RateLimitException of(String msgKey, Object... args) {
        return new RateLimitException(ErrorSpec.withKey(GenericErrorCode.TOO_MANY_REQUESTS, msgKey, args));
    }

    /** 限流，码与文案都由码表给 */
    public static RateLimitException of(ErrorCode errorCode, Object... args) {
        return new RateLimitException(ErrorSpec.ofChecked(errorCode, Fault.RATE_LIMIT, args));
    }

    /** 带 {@code ext}（如 {@code retryAfterSeconds}），前端据此起倒计时 */
    public RateLimitException withExt(Object ext) {
        return new RateLimitException(spec().withExt(ext));
    }
}
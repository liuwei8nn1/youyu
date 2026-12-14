package com.youyu.common.exception;

import com.youyu.common.model.Result;

/**
 * 触发限流 / 防抖：对应 <b>HTTP 429</b>。
 * <p>
 * 独立成类而不复用 {@link BusinessFaultException#ofCode(String, String, Object...)}：429 是唯一
 * 一个「有真实状态码、又要带 {@code ext}」的场景，前端靠状态码就能统一重试，不该再让它落进 200 的池子。
 */
public class RateLimitException extends YouyuException {

    private RateLimitException(ErrorSpec spec) {
        super(spec);
    }

    public static RateLimitException of(String msgKey, Object... args) {
        return new RateLimitException(ErrorSpec.of(Fault.RATE_LIMIT, Result.TOO_MANY_REQUESTS, msgKey, args));
    }

    /** 带 {@code ext}（如 {@code retryAfterSeconds}），前端据此起倒计时 */
    public RateLimitException withExt(Object ext) {
        return new RateLimitException(spec().withExt(ext));
    }
}

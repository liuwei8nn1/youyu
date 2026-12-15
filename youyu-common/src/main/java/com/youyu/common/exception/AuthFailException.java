package com.youyu.common.exception;


/**
 * 认证失败（未登录、凭据无效、token 无效）：对应 <b>HTTP 401</b>。
 * <p>
 * 状态码由<b>码表那一行</b>决定（{@link ErrorCode#httpStatus()}），不由 code 字符串查表 ——
 * 「401 还是 403」不再依赖一张需要人工维护的白名单。
 * <p>
 * 码默认是 {@link GenericErrorCode#UNAUTHORIZED}（401001）；只接受 {@code fault == Fault.UNAUTHORIZED} 的码。
 * 401002（Access Token 过期）/ 401003（Refresh Token 过期）的 fault 是 {@code BUSINESS}（HTTP 200 + 业务码，
 * 预期内续期不进 4xx 面板），要用 {@link BusinessFaultException#withKey} 抛，不能用本类 —— 用错会抛
 * {@link IllegalArgumentException}（编程错误），不会静默返回 200。
 */
public class AuthFailException extends YouyuException {

    private AuthFailException(ErrorSpec spec) {
        super(spec);
    }

    /** 未登录 / 凭据无效，body code 固定 401001，文案用调用点的 key */
    public static AuthFailException of(String msgKey, Object... args) {
        return new AuthFailException(ErrorSpec.withKey(GenericErrorCode.UNAUTHORIZED, msgKey, args));
    }

    /** 认证失败，码与文案都由码表给 */
    public static AuthFailException of(ErrorCode errorCode, Object... args) {
        return new AuthFailException(ErrorSpec.ofChecked(errorCode, Fault.UNAUTHORIZED, args));
    }

    /** 认证失败，码由码表给，文案用调用点的 key */
    public static AuthFailException withKey(ErrorCode errorCode, String msgKey, Object... args) {
        return new AuthFailException(ErrorSpec.withKeyChecked(errorCode, Fault.UNAUTHORIZED, msgKey, args));
    }
}
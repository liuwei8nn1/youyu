package com.youyu.common.exception;


/**
 * 认证失败（未登录、凭据无效、token 失效）：对应 <b>HTTP 401</b>。
 * <p>
 * 状态码由<b>类型</b>决定，不由 code 字符串查表 —— 「401 还是 403」不再依赖一张需要人工维护的白名单。
 * <p>
 * 码默认是 {@link GenericErrorCode#UNAUTHORIZED}（401001）；需要 401002 / 401003 这类细分码时，
 * 用 {@code of(GenericErrorCode.ACCESS_TOKEN_EXPIRED)} 或 {@code withKey(...)} 显式给。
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
        return new AuthFailException(ErrorSpec.of(errorCode, args));
    }

    /** 认证失败，码由码表给，文案用调用点的 key */
    public static AuthFailException withKey(ErrorCode errorCode, String msgKey, Object... args) {
        return new AuthFailException(ErrorSpec.withKey(errorCode, msgKey, args));
    }
}
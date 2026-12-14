package com.youyu.common.exception;

import com.youyu.common.model.Result;

/**
 * 认证失败（未登录、凭据无效、token 失效）：对应 <b>HTTP 401</b>。
 * <p>
 * 状态码由<b>类型</b>决定，不由 code 字符串查表 —— 「401 还是 403」不再依赖一张需要人工维护的白名单。
 */
public class AuthFailException extends YouyuException {

    public AuthFailException(String code, String msgKey) {
        super(ErrorSpec.of(Fault.AUTH, code, msgKey));
    }

    public AuthFailException(String msgKey) {
        this(Result.UNAUTHORIZED, msgKey);
    }
}

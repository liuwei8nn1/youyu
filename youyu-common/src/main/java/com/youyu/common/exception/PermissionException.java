package com.youyu.common.exception;

import com.youyu.common.model.Result;

/**
 * 权限不足：对应 <b>HTTP 403</b>。与 {@link AuthFailException}（401）靠类型区分，不靠 code 字符串查表。
 */
public class PermissionException extends YouyuException {

    public PermissionException(String code, String msgKey) {
        super(ErrorSpec.of(Fault.AUTH, code, msgKey));
    }

    public PermissionException(String msgKey) {
        this(Result.PERMISSION_DENIED, msgKey);
    }
}

package com.youyu.common.exception;


/**
 * 权限不足：对应 <b>HTTP 403</b>。与 {@link AuthFailException}（401）靠类型区分，不靠 code 字符串查表。
 * <p>
 * 码默认是 {@link GenericErrorCode#PERMISSION_DENIED}（403002）；403001（禁止访问）用
 * {@code of(GenericErrorCode.FORBIDDEN)} 显式给。
 */
public class PermissionException extends YouyuException {

    private PermissionException(ErrorSpec spec) {
        super(spec);
    }

    /** 权限不足，body code 固定 403002，文案用调用点的 key */
    public static PermissionException of(String msgKey, Object... args) {
        return new PermissionException(ErrorSpec.withKey(GenericErrorCode.PERMISSION_DENIED, msgKey, args));
    }

    /** 权限不足，码与文案都由码表给 */
    public static PermissionException of(ErrorCode errorCode, Object... args) {
        return new PermissionException(ErrorSpec.of(errorCode, args));
    }

    /** 权限不足，码由码表给，文案用调用点的 key */
    public static PermissionException withKey(ErrorCode errorCode, String msgKey, Object... args) {
        return new PermissionException(ErrorSpec.withKey(errorCode, msgKey, args));
    }
}
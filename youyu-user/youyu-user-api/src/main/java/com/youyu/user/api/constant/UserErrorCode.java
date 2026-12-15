package com.youyu.user.api.constant;

import com.youyu.common.exception.ErrorCode;
import com.youyu.common.exception.Fault;

/**
 * user 域专属错误码（码段 1xx）。
 * <p>
 * 只放真正属于 user 域、前端需要单独识别的失败。跨服务同语义的失败复用
 * {@link com.youyu.common.exception.GenericErrorCode}：数据不存在 → {@code RESOURCE_NOT_FOUND}，
 * 当前状态不允许 → {@code STATE_NOT_ALLOWED}，具体提示用 {@code withKey(code, key)} 覆盖文案。
 */
public enum UserErrorCode implements ErrorCode {

    /** 头像取值不合法：内置头像编码不存在 / 非内置头像也不是合法的 fileId */
    USER_AVATAR_INVALID("400101", UserI18nKey.USER_AVATAR_UNSUPPORTED, Fault.BUSINESS),

    /** 商户主账号受保护：角色不可改、不可删除、不可停用 */
    MERCHANT_OWNER_PROTECTED("400102", UserI18nKey.EMPLOYEE_OWNER_ROLE_IMMUTABLE, Fault.CLIENT),
    ;

    private final String code;
    private final String msgKey;
    private final Fault fault;

    UserErrorCode(String code, String msgKey, Fault fault) {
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
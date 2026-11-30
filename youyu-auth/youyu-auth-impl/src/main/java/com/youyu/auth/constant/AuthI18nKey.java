package com.youyu.auth.constant;

import com.youyu.common.constant.BaseI18nKey;

/**
 * Auth 领域国际化键值常量
 * <p>
 * 继承 {@link BaseI18nKey}，扩展 auth 模块专属的国际化 key。
 * 对应的翻译文件为 {@code messages-auth*.properties}。
 */
public class AuthI18nKey extends BaseI18nKey {

    // ==================== 登录校验相关 ====================
    /** 设备唯一标识不能为空 */
    public static final String AUTH_LOGIN_DEVICE_UNIQUE_ID_REQUIRED = "auth.login.deviceUniqueId.required";

    /** 终端类型不能为空 */
    public static final String AUTH_LOGIN_CLIENT_TYPE_REQUIRED = "auth.login.clientType.required";

    /** 不支持的终端类型 */
    public static final String AUTH_LOGIN_CLIENT_TYPE_INVALID = "auth.login.clientType.invalid";

    /** 登录类型不能为空 */
    public static final String AUTH_LOGIN_LOGIN_TYPE_REQUIRED = "auth.login.loginType.required";

    /** 不支持的登录类型 */
    public static final String AUTH_LOGIN_LOGIN_TYPE_INVALID = "auth.login.loginType.invalid";

    /** 账号不能为空 */
    public static final String AUTH_LOGIN_CREDENTIAL_REQUIRED = "auth.login.credential.required";

    /** 密码不能为空 */
    public static final String AUTH_LOGIN_PASSWORD_REQUIRED = "auth.login.password.required";

    /** 验证码不能为空 */
    public static final String AUTH_LOGIN_VERIFY_CODE_REQUIRED = "auth.login.verifyCode.required";

}
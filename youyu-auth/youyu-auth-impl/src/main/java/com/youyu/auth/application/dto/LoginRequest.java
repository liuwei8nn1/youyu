package com.youyu.auth.application.dto;

import com.youyu.auth.constant.AuthI18nKey;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.common.i18n.I18N;
import com.youyu.framework.context.UserType;
import lombok.Data;

/**
 * 登录请求
 * <p>
 * 实现 {@link Form} 接口，通过 {@code validate()} 做字段级校验（非空、互斥关系），
 * 业务级校验（用户是否存在、密码是否正确）在 {@code LoginApplicationService} 中处理。
 *
 * @author LiuWei
 * @see CheckForm
 * @see com.youyu.auth.application.service.LoginApplicationService
 * @since 2026/9/29
 */
@Data
@CheckForm(label = "用户登录")
public class LoginRequest implements Form {

    /** 设备唯一id */
    private String deviceUniqueId;

    /** 登录类型：USERNAME / PHONE / EMAIL */
    private String loginType;

    /** 凭证（用户名/手机号/邮箱） */
    private String credential;

    /** 密码（仅用户名登录需要） */
    private String password;

    /** 验证码（仅手机/邮箱登录需要） */
    private String verifyCode;

    /**
     * 用户类型：1-user, 2-merchant
     *
     * @see UserType
     */
    private Integer userType;

    /**
     * 是否记住登录
     * <p>
     * true=签发长有效期 refresh token（并下发持久 Cookie）；false=签发会话级 refresh token。
     * 不传按 false 处理。
     */
    private Boolean rememberMe;

    @Override
    public void validate() {
        I18N.assertTrue(deviceUniqueId != null && !deviceUniqueId.isBlank(), AuthI18nKey.AUTH_LOGIN_DEVICE_UNIQUE_ID_REQUIRED);
        I18N.assertTrue(loginType != null && !loginType.isBlank(), AuthI18nKey.AUTH_LOGIN_LOGIN_TYPE_REQUIRED);
        I18N.assertTrue("USERNAME".equals(loginType) || "PHONE".equals(loginType) || "EMAIL".equals(loginType),
                AuthI18nKey.AUTH_LOGIN_LOGIN_TYPE_INVALID, loginType);
        I18N.assertTrue(credential != null && !credential.isBlank(), AuthI18nKey.AUTH_LOGIN_CREDENTIAL_REQUIRED);

        if ("USERNAME".equals(loginType)) {
            I18N.assertTrue(password != null && !password.isBlank(), AuthI18nKey.AUTH_LOGIN_PASSWORD_REQUIRED);
        } else {
            I18N.assertTrue(verifyCode != null && !verifyCode.isBlank(), AuthI18nKey.AUTH_LOGIN_VERIFY_CODE_REQUIRED);
        }
    }
}
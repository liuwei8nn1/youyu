package com.youyu.auth.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.youyu.auth.api.constant.AuthI18nKey;
import com.youyu.common.enums.TerminalType;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.common.i18n.I18N;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.context.UserType;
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
@Schema(description = "登录请求")
public class LoginRequest implements Form {

    /** 设备唯一id */
    @Schema(description = "设备唯一ID")
    private String deviceUniqueId;

    /**
     * 终端类型（客户端上报，见 {@link com.youyu.common.enums.TerminalType}）
     * <p>
     * <b>为什么必须由客户端给</b>：只有端自己知道它是电脑网页、手机网页还是小程序；
     * UA 判不出来（小程序固定是微信 webview、iPad 会伪装成 Mac、F12 还能切设备模式）。
     * <p>
     * 服务端只做展示与统计，<b>不拿它做登录策略</b>；真要用于策略，需再用网关注入的
     * {@code YY-Client-Scene} 交叉校验（当前未做）。取值 {@code WEB_PC} / {@code WEB_H5} /
     * {@code APP_IOS} / {@code APP_ANDROID} / {@code MINI_WECHAT} / {@code MINI_ALIPAY}。
     */
    @Schema(description = "终端类型 code（WEB_PC / WEB_H5 / APP_IOS / APP_ANDROID / MINI_WECHAT / MINI_ALIPAY）")
    private String clientType;

    /** 登录类型：USERNAME（用户名 + 密码）/ PHONE（手机号 + 短信验证码） */
    @Schema(description = "登录类型（USERNAME / PHONE）")
    private String loginType;

    /** 凭证（用户名/手机号/邮箱） */
    @Schema(description = "登录凭证（用户名 / 手机号 / 邮箱）")
    private String credential;

    /** 密码（仅用户名登录需要） */
    @Schema(description = "密码（用户名登录时必填）")
    private String password;

    /**
     * 短信验证码：<b>只有手机号验证码登录（loginType=PHONE）才需要</b>。
     * <p>
     * 用户名 + 密码登录不需要验证码，别在这里加无条件必填。
     */
    @Schema(description = "短信验证码（仅 loginType=PHONE 时必填）")
    private String verifyCode;

    /**
     * 用户类型：1-user, 2-merchant
     *
     * @see UserType
     */
    @Schema(description = "用户类型：1-user, 2-merchant（0-未知 1-顾客 2-员工）", allowableValues = {"0", "1", "2"})
    private Integer userType;

    /**
     * 是否记住登录
     * <p>
     * true=签发长有效期 refresh token（并下发持久 Cookie）；false=签发会话级 refresh token。
     * 不传按 false 处理。
     */
    @Schema(description = "是否记住登录（true 签发长有效期 refresh token）")
    private Boolean rememberMe;

    @Override
    public void validate() {
        AssertParam.assertTrue(deviceUniqueId != null && !deviceUniqueId.isBlank(), AuthI18nKey.AUTH_LOGIN_DEVICE_UNIQUE_ID_REQUIRED);
        AssertParam.assertTrue(clientType != null && !clientType.isBlank(), AuthI18nKey.AUTH_LOGIN_CLIENT_TYPE_REQUIRED);
        AssertParam.assertTrue(TerminalType.of(clientType) != null, AuthI18nKey.AUTH_LOGIN_CLIENT_TYPE_INVALID, clientType);
        AssertParam.assertTrue(loginType != null && !loginType.isBlank(), AuthI18nKey.AUTH_LOGIN_LOGIN_TYPE_REQUIRED);
        // 只开放「用户名 + 密码」和「手机号 + 短信码」两种。
        // EMAIL 没有邮箱验证码通道，也不走密码：放进来会变成「要了码但不验码」，
        // 填任意非空字符串就能登录任意已注册邮箱 —— 白名单直接拒掉，别再留假必填。
        AssertParam.assertTrue("USERNAME".equals(loginType) || "PHONE".equals(loginType),
                AuthI18nKey.AUTH_LOGIN_LOGIN_TYPE_INVALID, loginType);
        AssertParam.assertTrue(credential != null && !credential.isBlank(), AuthI18nKey.AUTH_LOGIN_CREDENTIAL_REQUIRED);

        // 密码登录不需要验证码；只有手机验证码登录才要（校验在 LoginApplicationService 里做）
        if ("USERNAME".equals(loginType)) {
            AssertParam.assertTrue(password != null && !password.isBlank(), AuthI18nKey.AUTH_LOGIN_PASSWORD_REQUIRED);
        } else {
            AssertParam.assertTrue(verifyCode != null && !verifyCode.isBlank(), AuthI18nKey.AUTH_LOGIN_VERIFY_CODE_REQUIRED);
        }
    }
}
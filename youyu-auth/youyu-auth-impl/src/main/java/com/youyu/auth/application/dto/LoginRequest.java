package com.youyu.auth.application.dto;

import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.common.validator.ValidateException;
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

    @Override
    public void validate() {
        if (deviceUniqueId == null || deviceUniqueId.isBlank()) {
            throw new ValidateException("设备唯一标识不能为空");
        }
        if (loginType == null || loginType.isBlank()) {
            throw new ValidateException("登录类型不能为空");
        }
        if (!"USERNAME".equals(loginType) && !"PHONE".equals(loginType) && !"EMAIL".equals(loginType)) {
            throw new ValidateException("不支持的登录类型: " + loginType);
        }
        if (credential == null || credential.isBlank()) {
            throw new ValidateException("账号不能为空");
        }

        if ("USERNAME".equals(loginType)) {
            if (password == null || password.isBlank()) {
                throw new ValidateException("密码不能为空");
            }
        } else {
            if (verifyCode == null || verifyCode.isBlank()) {
                throw new ValidateException("验证码不能为空");
            }
        }
    }
}
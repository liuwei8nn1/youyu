package com.youyu.auth.api.dto;

import com.youyu.common.validator.*;
import com.youyu.framework.context.UserType;
import lombok.Data;

/**
 * 用户注册请求
 */
@Data
@CheckForm(label = "用户注册")
public class RegisterRequest implements Form {

    @Check
    private String username;
    @Check
    private String password;
    @Phone
    private String phone;
    @Email
    private String email;
    /**
     * 用户类型
     * @see UserType
     */
    private Integer userType;
    @Check
    private String nickname;

    @Override
    public void validate() {
        if (username.length() < 3 || username.length() > 50) {
            throw new ValidateException("用户名长度必须在3-50个字符之间");
        }
        if (password.length() < 6) {
            throw new ValidateException("密码长度不能少于6位");
        }
    }
}
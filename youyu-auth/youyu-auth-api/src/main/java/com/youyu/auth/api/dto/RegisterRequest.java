package com.youyu.auth.api.dto;

import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.*;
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
    @Check
    private String nickname;

    @Override
    public void validate() {
        if (username.length() < 3 || username.length() > 50) {
            throw new ValidateException(I18N.msg(BaseI18nKey.USER_USERNAME_SIZE, 3, 50));
        }
        PasswordPolicy.validate(password);
    }
}

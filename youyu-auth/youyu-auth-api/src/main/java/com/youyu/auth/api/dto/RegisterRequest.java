package com.youyu.auth.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.youyu.auth.api.constant.AuthI18nKey;
import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.*;
import lombok.Data;

/**
 * 用户注册请求
 */
@Data
@CheckForm(label = "用户注册")
@Schema(description = "用户注册请求")
public class RegisterRequest implements Form {

    @Schema(description = "用户名（3-50 位）")
    @Check(value = "用户名")
    private String username;
    @Schema(description = "密码")
    @Check(value = "密码")
    private String password;
    @Schema(description = "手机号")
    @Check(value = "手机号", required = false)
    @Phone
    private String phone;
    @Schema(description = "邮箱")
    @Check(value = "邮箱", required = false)
    @Email
    private String email;
    @Schema(description = "昵称")
    @Check(value = "昵称")
    private String nickname;

    @Override
    public void validate() {
        if (username.length() < 3 || username.length() > 50) {
            throw new ValidateException(I18N.msg(AuthI18nKey.AUTH_IDENTITY_USERNAME_SIZE, 3, 50));
        }
        PasswordPolicy.validate(password);
    }
}

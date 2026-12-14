package com.youyu.auth.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.youyu.auth.api.constant.AuthI18nKey;
import com.youyu.common.validator.*;
import lombok.Data;
import com.youyu.common.i18n.AssertParam;

/**
 * 用户注册请求
 */
@Data
@CheckForm
@Schema(description = "用户注册请求")
public class RegisterRequest implements Form {

    @Schema(description = "用户名（3-50 位）")
    @Check
    private String username;
    @Schema(description = "密码")
    @Check
    private String password;
    @Schema(description = "手机号")
    @Check(required = false)
    @Phone
    private String phone;
    @Schema(description = "邮箱")
    @Check(required = false)
    @Email
    private String email;
    @Schema(description = "昵称")
    @Check
    private String nickname;

    @Override
    public void validate() {
        AssertParam.assertTrue(username.length() >= 3 && username.length() <= 50, AuthI18nKey.AUTH_IDENTITY_USERNAME_SIZE,  3,  50);
        PasswordPolicy.validate(password);
    }
}

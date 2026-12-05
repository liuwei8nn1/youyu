package com.youyu.auth.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.youyu.common.constant.BaseI18nKey;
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
    @Check
    private String username;
    @Schema(description = "密码")
    @Check
    private String password;
    @Schema(description = "手机号")
    @Phone
    private String phone;
    @Schema(description = "邮箱")
    @Email
    private String email;
    @Schema(description = "昵称")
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

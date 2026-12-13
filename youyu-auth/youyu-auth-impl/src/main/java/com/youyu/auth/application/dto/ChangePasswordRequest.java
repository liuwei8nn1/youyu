package com.youyu.auth.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.youyu.auth.api.constant.AuthI18nKey;
import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.common.validator.PasswordPolicy;
import com.youyu.common.validator.ValidateException;
import lombok.Data;

/**
 * 修改密码请求
 * <p>
 * 只收「原密码 + 新密码」：身份由登录态决定（{@code ProxyRequest.getUserInfo().getSid()}），
 * 不从请求体收 {@code identityId} —— 否则任何人拿到别人的 identityId 就能改别人的密码。
 */
@Data
@CheckForm(label = "修改密码")
@Schema(description = "修改密码请求")
public class ChangePasswordRequest implements Form {

    @Schema(description = "原密码")
    private String oldPassword;
    @Schema(description = "新密码")
    private String newPassword;

    @Override
    public void validate() {
        if (oldPassword == null || oldPassword.isEmpty()) {
            throw new ValidateException(I18N.msg(AuthI18nKey.AUTH_PASSWORD_OLD_REQUIRED));
        }
        if (newPassword == null || newPassword.isEmpty()) {
            throw new ValidateException(I18N.msg(AuthI18nKey.AUTH_PASSWORD_NEW_REQUIRED));
        }
        PasswordPolicy.validate(newPassword);
    }
}
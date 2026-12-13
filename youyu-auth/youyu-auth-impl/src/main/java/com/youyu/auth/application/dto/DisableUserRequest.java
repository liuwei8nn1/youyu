package com.youyu.auth.application.dto;

import com.youyu.auth.api.constant.AuthI18nKey;
import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.common.validator.ValidateException;
import lombok.Data;

@Data
@CheckForm(label = "禁用用户")
public class DisableUserRequest implements Form {
    private Long userId;
    private Integer userType;
    private String reason;

    @Override
    public void validate() {
        if (userId == null) {
            throw new ValidateException(I18N.msg(AuthI18nKey.AUTH_USER_ID_REQUIRED));
        }
        if (userType == null) {
            throw new ValidateException(I18N.msg(AuthI18nKey.AUTH_USER_TYPE_REQUIRED));
        }
    }
}
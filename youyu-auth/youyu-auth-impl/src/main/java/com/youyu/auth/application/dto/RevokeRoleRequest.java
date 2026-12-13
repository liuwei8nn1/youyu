package com.youyu.auth.application.dto;

import com.youyu.auth.api.constant.AuthI18nKey;
import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.common.validator.ValidateException;
import lombok.Data;

@Data
@CheckForm(label = "撤销角色")
public class RevokeRoleRequest implements Form {
    private Long userIdentityId;
    private Long roleId;

    @Override
    public void validate() {
        if (userIdentityId == null) {
            throw new ValidateException(I18N.msg(AuthI18nKey.AUTH_IDENTITY_ID_REQUIRED));
        }
        if (roleId == null) {
            throw new ValidateException(I18N.msg(AuthI18nKey.AUTH_ROLE_ID_REQUIRED));
        }
    }
}
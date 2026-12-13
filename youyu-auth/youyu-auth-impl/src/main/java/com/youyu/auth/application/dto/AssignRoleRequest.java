package com.youyu.auth.application.dto;

import com.youyu.auth.api.constant.AuthI18nKey;
import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.common.validator.ValidateException;
import lombok.Data;

@Data
@CheckForm(label = "分配角色")
public class AssignRoleRequest implements Form {
    private Long userIdentityId;
    private Long userId;
    private Integer userType;
    private Long roleId;

    @Override
    public void validate() {
        if (roleId == null) {
            throw new ValidateException(I18N.msg(AuthI18nKey.AUTH_ROLE_ID_REQUIRED));
        }
        if (userIdentityId == null && (userId == null || userType == null)) {
            throw new ValidateException(I18N.msg(AuthI18nKey.AUTH_IDENTITY_OR_PAIR_REQUIRED));
        }
    }
}
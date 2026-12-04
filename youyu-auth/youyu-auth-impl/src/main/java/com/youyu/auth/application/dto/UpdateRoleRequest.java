package com.youyu.auth.application.dto;

import com.youyu.auth.constant.AuthI18nKey;
import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.common.validator.ValidateException;
import com.youyu.common.context.UserType;
import lombok.Data;

@Data
@CheckForm(label = "更新角色")
public class UpdateRoleRequest implements Form {
    private Long roleId;
    private String roleName;
    private String description;
    private Integer userType;
    private Integer sortOrder;

    @Override
    public void validate() {
        if (roleId == null) {
            throw new ValidateException(I18N.msg(AuthI18nKey.AUTH_ROLE_ID_REQUIRED));
        }
        if (roleName == null || roleName.isBlank()) {
            throw new ValidateException(I18N.msg(AuthI18nKey.AUTH_ROLE_NAME_REQUIRED));
        }
    }
}
package com.youyu.auth.application.dto;

import com.youyu.auth.api.constant.AuthI18nKey;
import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.common.validator.ValidateException;
import lombok.Data;

import java.util.List;

@Data
@CheckForm(label = "批量分配角色")
public class AssignRolesRequest implements Form {
    private Long userIdentityId;
    private Long userId;
    private Integer userType;
    private List<Long> roleIds;

    @Override
    public void validate() {
        if (userIdentityId == null && (userId == null || userType == null)) {
            throw new ValidateException(I18N.msg(AuthI18nKey.AUTH_IDENTITY_OR_PAIR_REQUIRED));
        }
    }
}
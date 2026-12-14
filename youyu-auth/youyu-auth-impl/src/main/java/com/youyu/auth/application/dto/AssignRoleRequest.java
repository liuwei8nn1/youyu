package com.youyu.auth.application.dto;

import com.youyu.auth.api.constant.AuthI18nKey;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;
import com.youyu.common.i18n.AssertParam;

@Data
@CheckForm
public class AssignRoleRequest implements Form {
    private Long userIdentityId;
    private Long userId;
    private Integer userType;
    private Long roleId;

    @Override
    public void validate() {
        AssertParam.assertNotNull(roleId, AuthI18nKey.AUTH_ROLE_ID_REQUIRED);
        AssertParam.assertTrue(userIdentityId == null && (userId != null && userType != null), AuthI18nKey.AUTH_IDENTITY_OR_PAIR_REQUIRED);
    }
}
package com.youyu.auth.application.dto;

import com.youyu.auth.api.constant.AuthI18nKey;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

import java.util.List;
import com.youyu.common.i18n.AssertParam;

@Data
@CheckForm
public class AssignRolesRequest implements Form {
    private Long userIdentityId;
    private Long userId;
    private Integer userType;
    private List<Long> roleIds;

    @Override
    public void validate() {
        AssertParam.assertTrue(userIdentityId == null && (userId != null && userType != null), AuthI18nKey.AUTH_IDENTITY_OR_PAIR_REQUIRED);
    }
}
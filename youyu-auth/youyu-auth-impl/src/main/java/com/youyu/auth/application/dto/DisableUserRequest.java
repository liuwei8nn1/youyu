package com.youyu.auth.application.dto;

import com.youyu.auth.api.constant.AuthI18nKey;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;
import com.youyu.common.i18n.AssertParam;

@Data
@CheckForm
public class DisableUserRequest implements Form {
    private Long userId;
    private Integer userType;
    private String reason;

    @Override
    public void validate() {
        AssertParam.assertNotNull(userId, AuthI18nKey.AUTH_USER_ID_REQUIRED);
        AssertParam.assertNotNull(userType, AuthI18nKey.AUTH_USER_TYPE_REQUIRED);
    }
}
package com.youyu.auth.application.dto;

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
            throw new ValidateException("用户身份ID不能为空");
        }
        if (roleId == null) {
            throw new ValidateException("角色ID不能为空");
        }
    }
}
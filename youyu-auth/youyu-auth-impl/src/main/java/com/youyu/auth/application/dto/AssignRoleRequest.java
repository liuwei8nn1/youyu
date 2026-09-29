package com.youyu.auth.application.dto;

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
            throw new ValidateException("角色ID不能为空");
        }
        if (userIdentityId == null && (userId == null || userType == null)) {
            throw new ValidateException("userIdentityId 或 (userId + userType) 必须提供其一");
        }
    }
}
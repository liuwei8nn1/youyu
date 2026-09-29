package com.youyu.auth.application.dto;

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
            throw new ValidateException("userIdentityId 或 (userId + userType) 必须提供其一");
        }
    }
}
package com.youyu.auth.application.dto;

import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.common.validator.ValidateException;
import com.youyu.framework.context.UserType;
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
            throw new ValidateException("角色ID不能为空");
        }
        if (roleName == null || roleName.isBlank()) {
            throw new ValidateException("角色名称不能为空");
        }
    }
}
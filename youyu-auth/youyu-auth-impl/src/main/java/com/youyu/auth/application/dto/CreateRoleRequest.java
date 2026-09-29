package com.youyu.auth.application.dto;

import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.common.validator.ValidateException;
import com.youyu.framework.context.UserType;
import lombok.Data;

@Data
@CheckForm(label = "创建角色")
public class CreateRoleRequest implements Form {
    private String roleCode;
    private String roleName;
    private String description;
    private Integer userType;
    private Integer sortOrder;

    @Override
    public void validate() {
        if (roleCode == null || roleCode.isBlank()) {
            throw new ValidateException("角色编码不能为空");
        }
        if (roleName == null || roleName.isBlank()) {
            throw new ValidateException("角色名称不能为空");
        }
        if (userType == null) {
            throw new ValidateException("用户类型不能为空");
        }
    }
}
package com.youyu.auth.application.dto;

import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.common.validator.ValidateException;
import lombok.Data;

import java.util.List;

@Data
@CheckForm(label = "分配角色菜单")
public class AssignMenusRequest implements Form {
    private Long roleId;
    private List<Long> menuIds;

    @Override
    public void validate() {
        if (roleId == null) {
            throw new ValidateException("角色ID不能为空");
        }
    }
}
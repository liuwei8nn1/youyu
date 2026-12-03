package com.youyu.auth.application.dto;

import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.common.validator.ValidateException;
import com.youyu.common.context.UserType;
import com.youyu.common.enums.RoleScope;
import lombok.Data;

@Data
@CheckForm(label = "更新菜单")
public class UpdateMenuRequest implements Form {
    private String name;
    private String path;
    private String component;
    private String icon;
    private String permissionCode;
    private Integer targetUserType;
    /** 归属作用域: 1-仅平台, 2-平台与商户（只有两态，不传保留原值） */
    private Integer scope;
    private Integer visible;
    private Integer status;
    private Integer sortOrder;
    private String redirect;

    @Override
    public void validate() {
        if (name == null || name.isBlank()) {
            throw new ValidateException("菜单名称不能为空");
        }
        if (scope != null && RoleScope.of(scope) == null) {
            throw new ValidateException("菜单归属只能是 1-仅平台 或 2-平台与商户: " + scope);
        }
    }
}

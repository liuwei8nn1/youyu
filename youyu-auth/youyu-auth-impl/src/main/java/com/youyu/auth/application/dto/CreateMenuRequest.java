package com.youyu.auth.application.dto;

import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.common.validator.ValidateException;
import com.youyu.common.context.UserType;
import lombok.Data;

@Data
@CheckForm(label = "创建菜单")
public class CreateMenuRequest implements Form {
    private Long parentId;
    private String name;
    private String path;
    private String component;
    private String icon;
    private String permissionCode;
    private Integer type;
    private Integer targetUserType;
    /** 归属作用域: 1-平台, 2-商户, 3-通用（默认） */
    private Integer scope;
    private Integer visible;
    private Integer sortOrder;
    private String redirect;

    @Override
    public void validate() {
        if (name == null || name.isBlank()) {
            throw new ValidateException("菜单名称不能为空");
        }
        if (type == null) {
            throw new ValidateException("菜单类型不能为空");
        }
    }
}
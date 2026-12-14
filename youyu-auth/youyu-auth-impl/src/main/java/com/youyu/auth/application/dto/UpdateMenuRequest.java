package com.youyu.auth.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.youyu.auth.api.constant.AuthI18nKey;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.common.context.UserType;
import com.youyu.common.enums.RoleScope;
import lombok.Data;
import com.youyu.common.i18n.AssertParam;

@Data
@CheckForm
public class UpdateMenuRequest implements Form {
    @Schema(description = "菜单名称")
    private String name;
    @Schema(description = "前端路由路径")
    private String path;
    @Schema(description = "前端组件路径")
    private String component;
    @Schema(description = "图标")
    private String icon;
    @Schema(description = "权限编码")
    private String permissionCode;
    @Schema(description = "目标用户类型（0-未知 1-顾客 2-员工）", allowableValues = {"0", "1", "2"})
    private Integer targetUserType;
    /** 归属作用域: 1-仅平台, 2-平台与商户（只有两态，不传保留原值） */
    @Schema(description = "归属作用域（1-仅平台 2-平台与商户）", allowableValues = {"1", "2"})
    private Integer scope;
    @Schema(description = "是否可见（0-隐藏 1-显示）")
    private Integer visible;
    @Schema(description = "启用状态（0-禁用 1-启用）", allowableValues = {"0", "1"})
    private Integer status;
    @Schema(description = "排序值")
    private Integer sortOrder;
    @Schema(description = "重定向路径")
    private String redirect;

    @Override
    public void validate() {
        AssertParam.assertTrue(name != null && !name.isBlank(), AuthI18nKey.AUTH_MENU_NAME_REQUIRED);
        AssertParam.assertTrue(scope == null || RoleScope.of(scope) != null, AuthI18nKey.AUTH_MENU_SCOPE_INVALID, scope);
    }
}

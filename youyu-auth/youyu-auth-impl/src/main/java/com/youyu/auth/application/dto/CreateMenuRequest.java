package com.youyu.auth.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.youyu.auth.api.constant.AuthI18nKey;
import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.common.validator.ValidateException;
import com.youyu.common.context.UserType;
import com.youyu.common.enums.RoleScope;
import lombok.Data;

@Data
@CheckForm(label = "创建菜单")
public class CreateMenuRequest implements Form {
    @Schema(description = "上级菜单ID")
    private Long parentId;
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
    @Schema(description = "菜单类型（目录 / 菜单 / 按钮）", allowableValues = {"1", "2", "3"})
    private Integer type;
    @Schema(description = "目标用户类型（0-未知 1-顾客 2-员工）", allowableValues = {"0", "1", "2"})
    private Integer targetUserType;
    /**
     * 归属作用域: 1-仅平台, 2-平台与商户；不传默认 1
     * <p>
     * 只有两态。传 3（历史的「通用」）会被拒绝：它在 {@code RoleScope} 里不存在，
     * 落库后 {@code assignMenusToRole} 两边的可授范围都不含它，菜单会变成谁都授不出去的死数据。
     */
    @Schema(description = "归属作用域（1-仅平台 2-平台与商户）", allowableValues = {"1", "2"})
    private Integer scope;
    @Schema(description = "是否可见（0-隐藏 1-显示）")
    private Integer visible;
    @Schema(description = "排序值")
    private Integer sortOrder;
    @Schema(description = "重定向路径")
    private String redirect;

    @Override
    public void validate() {
        if (name == null || name.isBlank()) {
            throw new ValidateException(I18N.msg(AuthI18nKey.AUTH_MENU_NAME_REQUIRED));
        }
        if (type == null) {
            throw new ValidateException(I18N.msg(AuthI18nKey.AUTH_MENU_TYPE_REQUIRED));
        }
        if (scope != null && RoleScope.of(scope) == null) {
            throw new ValidateException(I18N.msg(AuthI18nKey.AUTH_MENU_SCOPE_INVALID, scope));
        }
    }
}
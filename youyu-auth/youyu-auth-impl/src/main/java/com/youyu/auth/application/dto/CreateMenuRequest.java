package com.youyu.auth.application.dto;

import com.youyu.auth.constant.AuthI18nKey;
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
    private Long parentId;
    private String name;
    private String path;
    private String component;
    private String icon;
    private String permissionCode;
    private Integer type;
    private Integer targetUserType;
    /**
     * 归属作用域: 1-仅平台, 2-平台与商户；不传默认 1
     * <p>
     * 只有两态。传 3（历史的「通用」）会被拒绝：它在 {@code RoleScope} 里不存在，
     * 落库后 {@code assignMenusToRole} 两边的可授范围都不含它，菜单会变成谁都授不出去的死数据。
     */
    private Integer scope;
    private Integer visible;
    private Integer sortOrder;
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
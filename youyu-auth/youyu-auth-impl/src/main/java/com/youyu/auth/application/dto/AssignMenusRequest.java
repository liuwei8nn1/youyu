package com.youyu.auth.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.youyu.auth.api.constant.AuthI18nKey;
import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.common.validator.ValidateException;
import lombok.Data;

import java.util.List;

@Data
@CheckForm(label = "分配角色菜单")
public class AssignMenusRequest implements Form {
    @Schema(description = "角色ID")
    private Long roleId;
    @Schema(description = "全量目标菜单ID列表")
    private List<Long> menuIds;
    /**
     * 打开弹窗时角色的版本号（RoleVO.version）
     * <p>
     * 菜单是「全量替换」：不带版本号的话，两个人同时编辑同一个角色，
     * 后保存的会把先保存的整份权限覆盖掉，而双方都以为改成功了。
     * 不传则退化成「服务端刚查到的版本」，只在当前请求内有效，挡不住这种窗口。
     */
    @Schema(description = "角色版本号（乐观锁，从角色列表/详情原样带回）")
    private Integer version;

    @Override
    public void validate() {
        if (roleId == null) {
            throw new ValidateException(I18N.msg(AuthI18nKey.AUTH_ROLE_ID_REQUIRED));
        }
    }
}
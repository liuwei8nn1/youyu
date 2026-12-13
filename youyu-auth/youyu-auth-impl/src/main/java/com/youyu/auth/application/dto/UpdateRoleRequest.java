package com.youyu.auth.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.youyu.auth.api.constant.AuthI18nKey;
import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.common.validator.ValidateException;
import com.youyu.common.context.UserType;
import lombok.Data;

@Data
@CheckForm(label = "更新角色")
public class UpdateRoleRequest implements Form {
    @Schema(description = "角色ID")
    private Long roleId;
    @Schema(description = "角色名称")
    private String roleName;
    @Schema(description = "角色描述")
    private String description;
    @Schema(description = "用户类型（0-未知 1-顾客 2-员工）", allowableValues = {"0", "1", "2"})
    private Integer userType;
    @Schema(description = "排序值")
    private Integer sortOrder;

    @Override
    public void validate() {
        if (roleId == null) {
            throw new ValidateException(I18N.msg(AuthI18nKey.AUTH_ROLE_ID_REQUIRED));
        }
        if (roleName == null || roleName.isBlank()) {
            throw new ValidateException(I18N.msg(AuthI18nKey.AUTH_ROLE_NAME_REQUIRED));
        }
    }
}
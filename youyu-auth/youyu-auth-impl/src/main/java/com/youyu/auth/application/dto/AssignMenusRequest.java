package com.youyu.auth.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.youyu.auth.constant.AuthI18nKey;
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

    @Override
    public void validate() {
        if (roleId == null) {
            throw new ValidateException(I18N.msg(AuthI18nKey.AUTH_ROLE_ID_REQUIRED));
        }
    }
}
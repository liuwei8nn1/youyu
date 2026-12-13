package com.youyu.auth.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.youyu.auth.api.constant.AuthI18nKey;
import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.common.validator.ValidateException;
import lombok.Data;

/**
 * 创建角色入参
 * <p>
 * 没有 {@code merchantId}：归属由当前登录者决定（平台员工建平台角色，商户员工建本店角色），
 * 请求体传了也不认。
 */
@Data
@CheckForm(label = "创建角色")
@Schema(description = "创建角色入参")
public class CreateRoleRequest implements Form {
    @Schema(description = "角色编码")
    private String roleCode;
    @Schema(description = "角色名称")
    private String roleName;
    @Schema(description = "角色描述")
    private String description;
    /** 用户类型: 1-顾客, 2-员工（缺省 2） */
    @Schema(description = "用户类型: 1-顾客, 2-员工（缺省 2）", allowableValues = {"0", "1", "2"})
    private Integer userType;
    @Schema(description = "排序值")
    private Integer sortOrder;

    @Override
    public void validate() {
        if (roleCode == null || roleCode.isBlank()) {
            throw new ValidateException(I18N.msg(AuthI18nKey.AUTH_ROLE_CODE_REQUIRED));
        }
        if (roleName == null || roleName.isBlank()) {
            throw new ValidateException(I18N.msg(AuthI18nKey.AUTH_ROLE_NAME_REQUIRED));
        }
        if (userType == null) {
            throw new ValidateException(I18N.msg(AuthI18nKey.AUTH_USER_TYPE_REQUIRED));
        }
    }
}

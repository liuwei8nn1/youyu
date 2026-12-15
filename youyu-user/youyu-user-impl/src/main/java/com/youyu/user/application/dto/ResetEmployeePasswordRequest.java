package com.youyu.user.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.common.validator.PasswordPolicy;
import com.youyu.user.api.constant.UserI18nKey;
import lombok.Data;

/**
 * 重置员工密码请求
 * <p>
 * 管理员操作，不要求原密码；密码复杂度统一走 {@link PasswordPolicy}。
 */
@Data
@CheckForm
@Schema(description = "重置员工密码请求")
public class ResetEmployeePasswordRequest implements Form {

    /** 员工ID（接口路径扁平化后由请求体携带，不再走路径变量） */
    @Schema(description = "员工ID")
    private Long id;

    @Schema(description = "新密码")
    private String newPassword;

    @Override
    public void validate() {
        AssertParam.assertTrue(id != null, UserI18nKey.EMPLOYEE_ID_REQUIRED);
        PasswordPolicy.validate(newPassword);
    }
}

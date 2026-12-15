package com.youyu.user.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.user.api.constant.UserI18nKey;
import lombok.Data;

/**
 * 更新员工请求
 * <p>
 * 包含 {@code phone} / {@code email}：编辑页改这两项必须能落库，否则等于静默丢弃。
 * 用户名与归属不允许修改（登录名变更需要重建身份，不在 P1 范围）。
 */
@Data
@CheckForm
@Schema(description = "更新员工请求")
public class UpdateEmployeeRequest implements Form {

    @Schema(description = "员工ID")
    private Long id;
    @Schema(description = "手机号")
    private String phone;
    @Schema(description = "邮箱")
    private String email;
    @Schema(description = "部门ID")
    private Long deptId;
    @Schema(description = "岗位ID")
    private Long postId;
    @Schema(description = "启用状态（0-禁用 1-启用）", allowableValues = {"0", "1"})
    private Integer status;

    @Override
    public void validate() {
        AssertParam.assertTrue(id != null, UserI18nKey.EMPLOYEE_ID_REQUIRED);
        if (phone != null && !phone.isBlank()) {
            AssertParam.assertTrue(phone.matches("^1[3-9]\\d{9}$"), UserI18nKey.USER_PHONE_INVALID);
        }
        if (email != null && !email.isBlank()) {
            AssertParam.assertTrue(email.matches("^[\\w.-]+@[\\w.-]+\\.[a-zA-Z]{2,}$"), UserI18nKey.USER_EMAIL_INVALID);
        }
    }
}

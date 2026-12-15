package com.youyu.user.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.user.api.constant.UserI18nKey;
import lombok.Data;

/**
 * 更新部门请求
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Data
@CheckForm
@Schema(description = "更新部门请求")
public class UpdateDeptRequest implements Form {

    @Schema(description = "部门ID")
    private Long deptId;
    @Schema(description = "部门名称")
    private String deptName;
    @Schema(description = "部门编码（大写字母 / 数字 / 下划线）")
    private String deptCode;
    @Schema(description = "负责人")
    private String leader;
    @Schema(description = "联系电话")
    private String phone;
    @Schema(description = "联系邮箱")
    private String email;
    @Schema(description = "排序值")
    private Integer sortOrder;
    @Schema(description = "启用状态（0-禁用 1-启用）", allowableValues = {"0", "1"})
    private Integer status;

    @Override
    public void validate() {
        AssertParam.assertTrue(deptId != null, UserI18nKey.DEPT_ID_REQUIRED);
        if (deptCode != null && !deptCode.isBlank()) {
            AssertParam.assertTrue(deptCode.matches("^[A-Z0-9_]+$"), UserI18nKey.DEPT_CODE_FORMAT_INVALID);
        }
        if (phone != null && !phone.isBlank()) {
            AssertParam.assertTrue(phone.matches("^1[3-9]\\d{9}$"), UserI18nKey.USER_PHONE_INVALID);
        }
        if (email != null && !email.isBlank()) {
            AssertParam.assertTrue(email.matches("^[\\w.-]+@[\\w.-]+\\.[a-zA-Z]{2,}$"), UserI18nKey.USER_EMAIL_INVALID);
        }
    }
}
package com.youyu.user.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.user.api.constant.UserI18nKey;
import lombok.Data;

/**
 * 创建部门请求
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Data
@CheckForm
@Schema(description = "创建部门请求")
public class CreateDeptRequest implements Form {

    @Schema(description = "上级部门ID（顶级传 0）")
    private Long parentId;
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

    @Override
    public void validate() {
        AssertParam.assertTrue(deptName != null && !deptName.isBlank(), UserI18nKey.DEPT_NAME_REQUIRED);
        // 部门编码必填：商户开通时的根部门固定用 ROOT，人工建部门也必须给编码
        AssertParam.assertTrue(deptCode != null && !deptCode.isBlank(), UserI18nKey.DEPT_CODE_REQUIRED);
        AssertParam.assertTrue(deptCode.matches("^[A-Z0-9_]+$"), UserI18nKey.DEPT_CODE_FORMAT_INVALID);
        if (phone != null && !phone.isBlank()) {
            AssertParam.assertTrue(phone.matches("^1[3-9]\\d{9}$"), UserI18nKey.USER_PHONE_INVALID);
        }
        if (email != null && !email.isBlank()) {
            AssertParam.assertTrue(email.matches("^[\\w.-]+@[\\w.-]+\\.[a-zA-Z]{2,}$"), UserI18nKey.USER_EMAIL_INVALID);
        }
    }
}
package com.youyu.user.application.dto;

import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

/**
 * 创建部门请求
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Data
@CheckForm(label = "创建部门")
public class CreateDeptRequest implements Form {

    private Long parentId;
    private String deptName;
    private String deptCode;
    private String leader;
    private String phone;
    private String email;
    private Integer sortOrder;

    @Override
    public void validate() {
        I18N.assertTrue(deptName != null && !deptName.isBlank(), "部门名称不能为空");
        // 部门编码必填：商户开通时的根部门固定用 ROOT，人工建部门也必须给编码
        I18N.assertTrue(deptCode != null && !deptCode.isBlank(), "部门编码不能为空");
        I18N.assertTrue(deptCode.matches("^[A-Z0-9_]+$"), "部门编码只允许大写字母、数字和下划线");
        if (phone != null && !phone.isBlank()) {
            I18N.assertTrue(phone.matches("^1[3-9]\\d{9}$"), "手机号格式错误");
        }
        if (email != null && !email.isBlank()) {
            I18N.assertTrue(email.matches("^[\\w.-]+@[\\w.-]+\\.[a-zA-Z]{2,}$"), "邮箱格式错误");
        }
    }
}
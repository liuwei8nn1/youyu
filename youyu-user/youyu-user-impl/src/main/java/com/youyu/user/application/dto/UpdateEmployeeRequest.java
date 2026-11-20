package com.youyu.user.application.dto;

import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

/**
 * 更新员工请求
 * <p>
 * 包含 {@code phone} / {@code email}：编辑页改这两项必须能落库，否则等于静默丢弃。
 * 用户名与归属不允许修改（登录名变更需要重建身份，不在 P1 范围）。
 */
@Data
@CheckForm(label = "更新员工")
public class UpdateEmployeeRequest implements Form {

    private Long id;
    private String phone;
    private String email;
    private Long deptId;
    private Long postId;
    private Integer status;

    @Override
    public void validate() {
        I18N.assertTrue(id != null, "员工ID不能为空");
        if (phone != null && !phone.isBlank()) {
            I18N.assertTrue(phone.matches("^1[3-9]\\d{9}$"), "手机号格式错误");
        }
        if (email != null && !email.isBlank()) {
            I18N.assertTrue(email.matches("^[\\w.-]+@[\\w.-]+\\.[a-zA-Z]{2,}$"), "邮箱格式错误");
        }
    }
}

package com.youyu.user.application.dto;

import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

import java.util.List;

/**
 * 创建员工请求
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Data
@CheckForm(label = "创建员工")
public class CreateEmployeeRequest implements Form {

    private String username;
    private String password;
    private String phone;
    private String email;
    private Long deptId;
    private String position;
    private Integer status;
    private List<Long> roleIds;

    /**
     * 是否商户主账号
     * <p>仅当创建者是商户员工时可为 true
     */
    private Boolean owner;

    @Override
    public void validate() {
        I18N.assertTrue(username != null && !username.isBlank(), "用户名不能为空");
        I18N.assertTrue(password != null && !password.isBlank(), "密码不能为空");
        I18N.assertTrue(password != null && password.length() >= 6, "密码长度不能少于6位");
        if (phone != null && !phone.isBlank()) {
            I18N.assertTrue(phone.matches("^1[3-9]\\d{9}$"), "手机号格式错误");
        }
        if (email != null && !email.isBlank()) {
            I18N.assertTrue(email.matches("^[\\w.-]+@[\\w.-]+\\.[a-zA-Z]{2,}$"), "邮箱格式错误");
        }
    }
}
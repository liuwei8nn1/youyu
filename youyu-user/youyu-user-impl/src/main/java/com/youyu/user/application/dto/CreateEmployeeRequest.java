package com.youyu.user.application.dto;

import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.common.validator.PasswordPolicy;
import lombok.Data;

/**
 * 创建员工请求
 * <p>
 * 不接收 {@code merchantId} / {@code owner}：归属由当前登录者决定
 * （商户员工建出的员工归属本商户，平台员工建出的是平台员工），
 * 主账号只由商户注册流程产生。
 */
@Data
@CheckForm(label = "创建员工")
public class CreateEmployeeRequest implements Form {

    private String username;
    private String password;
    private String phone;
    private String email;
    private Long deptId;
    private Long postId;
    private Integer status;

    /** 初始角色；创建成功后按差集写入 */
    private java.util.List<Long> roleIds;

    @Override
    public void validate() {
        I18N.assertTrue(username != null && !username.isBlank(), "用户名不能为空");
        I18N.assertTrue(password != null && !password.isBlank(), "密码不能为空");
        PasswordPolicy.validate(password);
        if (phone != null && !phone.isBlank()) {
            I18N.assertTrue(phone.matches("^1[3-9]\\d{9}$"), "手机号格式错误");
        }
        if (email != null && !email.isBlank()) {
            I18N.assertTrue(email.matches("^[\\w.-]+@[\\w.-]+\\.[a-zA-Z]{2,}$"), "邮箱格式错误");
        }
    }
}

package com.youyu.user.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.youyu.common.i18n.I18N;
import com.youyu.common.i18n.AssertParam;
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
@Schema(description = "创建员工请求")
public class CreateEmployeeRequest implements Form {

    @Schema(description = "登录用户名（全局唯一）")
    private String username;
    @Schema(description = "初始密码")
    private String password;
    @Schema(description = "手机号")
    private String phone;
    @Schema(description = "邮箱")
    private String email;
    @Schema(description = "部门ID")
    private Long deptId;
    @Schema(description = "岗位ID")
    private Long postId;
    @Schema(description = "启用状态（0-禁用 1-启用）")
    private Integer status;

    /** 初始角色；创建成功后按差集写入 */
    @Schema(description = "角色ID列表")
    private java.util.List<Long> roleIds;

    @Override
    public void validate() {
        AssertParam.assertTrue(username != null && !username.isBlank(), "用户名不能为空");
        AssertParam.assertTrue(password != null && !password.isBlank(), "密码不能为空");
        PasswordPolicy.validate(password);
        if (phone != null && !phone.isBlank()) {
            AssertParam.assertTrue(phone.matches("^1[3-9]\\d{9}$"), "手机号格式错误");
        }
        if (email != null && !email.isBlank()) {
            AssertParam.assertTrue(email.matches("^[\\w.-]+@[\\w.-]+\\.[a-zA-Z]{2,}$"), "邮箱格式错误");
        }
    }
}

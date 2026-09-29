package com.youyu.auth.application.dto;

import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.common.validator.ValidateException;
import lombok.Data;

@Data
@CheckForm(label = "修改密码")
public class ChangePasswordRequest implements Form {
    private Long identityId;
    private Integer userType;
    private String oldPassword;
    private String newPassword;

    @Override
    public void validate() {
        if (identityId == null) {
            throw new ValidateException("身份ID不能为空");
        }
        if (userType == null) {
            throw new ValidateException("用户类型不能为空");
        }
        if (oldPassword == null || oldPassword.isEmpty()) {
            throw new ValidateException("原密码不能为空");
        }
        if (newPassword == null || newPassword.isEmpty()) {
            throw new ValidateException("新密码不能为空");
        }
        if (newPassword.length() < 6) {
            throw new ValidateException("新密码长度不能少于6位");
        }
    }
}
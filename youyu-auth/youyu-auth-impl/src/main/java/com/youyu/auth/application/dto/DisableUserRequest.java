package com.youyu.auth.application.dto;

import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.common.validator.ValidateException;
import lombok.Data;

@Data
@CheckForm(label = "禁用用户")
public class DisableUserRequest implements Form {
    private Long userId;
    private Integer userType;
    private String reason;

    @Override
    public void validate() {
        if (userId == null) {
            throw new ValidateException("用户ID不能为空");
        }
        if (userType == null) {
            throw new ValidateException("用户类型不能为空");
        }
    }
}
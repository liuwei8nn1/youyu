package com.youyu.auth.application.dto;

import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.common.validator.ValidateException;
import lombok.Data;

/**
 * 创建角色入参
 * <p>
 * 没有 {@code merchantId}：归属由当前登录者决定（平台员工建平台角色，商户员工建本店角色），
 * 请求体传了也不认。
 */
@Data
@CheckForm(label = "创建角色")
public class CreateRoleRequest implements Form {
    private String roleCode;
    private String roleName;
    private String description;
    /** 用户类型: 1-顾客, 2-员工（缺省 2） */
    private Integer userType;
    private Integer sortOrder;

    @Override
    public void validate() {
        if (roleCode == null || roleCode.isBlank()) {
            throw new ValidateException("角色编码不能为空");
        }
        if (roleName == null || roleName.isBlank()) {
            throw new ValidateException("角色名称不能为空");
        }
        if (userType == null) {
            throw new ValidateException("用户类型不能为空");
        }
    }
}

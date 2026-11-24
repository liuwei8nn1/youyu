package com.youyu.user.application.dto;

import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

/**
 * 重置员工密码请求
 * <p>
 * 管理员操作，不要求原密码；密码复杂度与注册保持一致，最短 6 位。
 */
@Data
@CheckForm(label = "重置密码")
public class ResetEmployeePasswordRequest implements Form {

    /** 员工ID（接口路径扁平化后由请求体携带，不再走路径变量） */
    private Long id;

    private String newPassword;

    @Override
    public void validate() {
        I18N.assertTrue(id != null, "员工ID不能为空");
        I18N.assertTrue(newPassword != null && newPassword.length() >= 6, "密码长度不能少于6位");
    }
}

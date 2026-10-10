package com.youyu.user.application.dto;

import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

/**
 * 保存/更新用户资料请求
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Data
@CheckForm(label = "保存用户资料")
public class SaveUserProfileRequest implements Form {

    private String nickname;
    private String avatar;
    private String email;
    private String phone;
    private Integer gender;
    private String birthday;
    private String signature;

    @Override
    public void validate() {
        if (phone != null && !phone.isBlank()) {
            I18N.assertTrue(phone.matches("^1[3-9]\\d{9}$"), "手机号格式错误");
        }
        if (email != null && !email.isBlank()) {
            I18N.assertTrue(email.matches("^[\\w.-]+@[\\w.-]+\\.[a-zA-Z]{2,}$"), "邮箱格式错误");
        }
    }

    public Long getGenderLong() {
        return gender != null ? Long.valueOf(gender) : null;
    }
}
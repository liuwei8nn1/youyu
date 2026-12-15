package com.youyu.user.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.user.api.constant.UserI18nKey;
import lombok.Data;

import java.time.LocalDate;

/**
 * 保存/更新用户资料请求
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Data
@CheckForm
@Schema(description = "保存/更新用户资料请求")
public class SaveUserProfileRequest implements Form {

    @Schema(description = "昵称")
    private String nickname;
    @Schema(description = "头像（文件服务 fileId）")
    private String avatar;
    @Schema(description = "邮箱")
    private String email;
    @Schema(description = "手机号")
    private String phone;
    @Schema(description = "性别（0-未知 1-男 2-女）")
    private Integer gender;
    @Schema(description = "生日（yyyy-MM-dd）")
    private LocalDate birthday; // 入参格式 yyyy-MM-dd
    @Schema(description = "个性签名")
    private String signature;

    @Override
    public void validate() {
        if (phone != null && !phone.isBlank()) {
            AssertParam.assertTrue(phone.matches("^1[3-9]\\d{9}$"), UserI18nKey.USER_PHONE_INVALID);
        }
        if (email != null && !email.isBlank()) {
            AssertParam.assertTrue(email.matches("^[\\w.-]+@[\\w.-]+\\.[a-zA-Z]{2,}$"), UserI18nKey.USER_EMAIL_INVALID);
        }
        if (birthday != null) {
            AssertParam.assertTrue(!birthday.isAfter(LocalDate.now()), UserI18nKey.USER_BIRTHDAY_FUTURE);
        }
    }

    public Long getGenderLong() {
        return gender != null ? Long.valueOf(gender) : null;
    }
}
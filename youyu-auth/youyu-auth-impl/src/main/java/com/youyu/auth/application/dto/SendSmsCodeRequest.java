package com.youyu.auth.application.dto;

import com.youyu.auth.api.constant.AuthI18nKey;
import com.youyu.common.i18n.I18N;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.common.validator.ValidateHelper;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 发送短信验证码请求
 * <p>
 * 只收手机号：场景（登录）由接口本身决定，不开放给客户端传——否则任何人都能
 * 用「重置密码」的额度绕过登录的冷却。
 */
@Data
@CheckForm(label = "发送短信验证码")
@Schema(description = "发送短信验证码请求")
public class SendSmsCodeRequest implements Form {

    @Schema(description = "手机号（中国大陆 11 位）")
    private String phone;

    @Override
    public void validate() {
        AssertParam.assertTrue(phone != null && !phone.isBlank(), AuthI18nKey.AUTH_SMS_PHONE_REQUIRED);
        AssertParam.assertTrue(ValidateHelper.PHONE_MATCHER.test(phone), AuthI18nKey.AUTH_SMS_PHONE_INVALID, phone);
    }
}

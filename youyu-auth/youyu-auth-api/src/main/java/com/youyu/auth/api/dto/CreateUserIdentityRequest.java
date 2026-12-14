package com.youyu.auth.api.dto;

import com.youyu.auth.api.constant.AuthI18nKey;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.common.i18n.I18N;
import com.youyu.common.i18n.AssertParam;
import lombok.Data;

/**
 * 创建用户身份请求DTO（内部服务调用）
 */
@Data
@CheckForm(label = "创建用户身份")
public class CreateUserIdentityRequest implements Form {
    /** 业务用户ID（员工场景下等于 yy_employee.id） */
    private Long userId;

    /** 用户名 */
    private String username;

    /** 密码（明文） */
    private String password;

    /** 手机号 */
    private String phone;

    /** 用户类型: 1-顾客, 2-员工（平台员工与商户员工统一） */
    private Integer userType;

    /**
     * 所属商户ID：0-平台员工，正整数-商户员工，null-C 端顾客
     * <p>
     * 员工场景必传，与 {@code yy_employee.merchant_id} 一致；auth 侧据此校验角色归属。
     */
    private Long merchantId;

    /** 是否启用 */
    private Boolean enabled;

    @Override
    public void validate() {
        AssertParam.assertTrue(userId != null, AuthI18nKey.AUTH_USER_ID_REQUIRED);
        AssertParam.assertTrue(username != null, AuthI18nKey.AUTH_IDENTITY_USERNAME_REQUIRED);
        AssertParam.assertTrue(userType != null, AuthI18nKey.AUTH_USER_TYPE_REQUIRED);
    }

}

package com.youyu.auth.api.dto;

import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.validator.Form;
import com.youyu.common.i18n.I18N;
import lombok.Data;

/**
 * 创建用户身份请求DTO（内部服务调用）
 */
@Data
public class CreateUserIdentityRequest implements Form {
    /** 用户名 */
    private String username;

    /** 密码（明文） */
    private String password;

    /** 手机号 */
    private String phone;

    /** 用户类型: 1-CUSTOMER, 2-ENTERPRISE, 3-PLATFORM */
    private Integer userType;

    /** 是否启用 */
    private Boolean enabled;

    @Override
    public void validate() {
        // 待调整
        I18N.assertTrue(username != null, BaseI18nKey.COMMON_INVALID_PARAM);
        I18N.assertTrue(userType != null, BaseI18nKey.COMMON_INVALID_PARAM);
    }

}
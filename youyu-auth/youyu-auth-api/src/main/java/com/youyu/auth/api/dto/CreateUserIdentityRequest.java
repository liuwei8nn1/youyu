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

    /** 是否启用 */
    private Boolean enabled;

    @Override
    public void validate() {
        I18N.assertTrue(userId != null, BaseI18nKey.COMMON_INVALID_PARAM);
        I18N.assertTrue(username != null, BaseI18nKey.COMMON_INVALID_PARAM);
        I18N.assertTrue(userType != null, BaseI18nKey.COMMON_INVALID_PARAM);
    }

}

package com.youyu.basics.api.meta.model;

import com.youyu.basics.api.constant.BasicsI18nKey;
import com.youyu.basics.api.meta.MetaValue;
import com.youyu.common.util.StringUtil;
import lombok.Data;
import com.youyu.common.exception.ClientFaultException;

/**
 * 客服联系方式配置值（{@code customer.service}）。
 * <p>
 * 示例配置值的落库形态（JSON）：
 * <pre>{@code
 * {
 *   "phone": "400-000-0000",
 *   "email": "support@example.com",
 *   "workingHours": "09:00-18:00",
 *   "wechat": "youyu-support"
 * }
 * }</pre>
 */
@Data
public class CustomerServiceConfig implements MetaValue {

    /** 客服电话 */
    private String phone;

    /** 客服邮箱 */
    private String email;

    /** 服务时间，如 09:00-18:00 */
    private String workingHours;

    /** 客服微信 */
    private String wechat;

    @Override
    public void validate() {
        if (StringUtil.isBlank(phone) && StringUtil.isBlank(email) && StringUtil.isBlank(wechat)) {
            throw ClientFaultException.of(BasicsI18nKey.META_TYPE_CUSTOMER_SERVICE_CONTACT_REQUIRED);
        }
    }
}

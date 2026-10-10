package com.youyu.user.application.dto;

import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

/**
 * 开通商户请求
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Data
@CheckForm(label = "开通商户")
public class CreateMerchantRequest implements Form {

    private String merchantName;
    private String merchantCode;
    private String logo;
    private String banner;
    private String description;
    private String contactName;
    private String contactPhone;

    /**
     * 状态: 0-停业, 1-营业；不传默认营业
     */
    private Integer status;

    @Override
    public void validate() {
        I18N.assertTrue(merchantName != null && !merchantName.isBlank(), "商户名称不能为空");
        I18N.assertTrue(merchantCode != null && !merchantCode.isBlank(), "商户编码不能为空");
        I18N.assertTrue(merchantCode != null && merchantCode.matches("^[A-Z0-9_]+$"), "商户编码只允许大写字母、数字和下划线");
        if (contactPhone != null && !contactPhone.isBlank()) {
            I18N.assertTrue(contactPhone.matches("^1[3-9]\\d{9}$"), "联系电话格式错误");
        }
    }
}
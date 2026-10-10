package com.youyu.user.application.dto;

import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

/**
 * 更新商户请求
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Data
@CheckForm(label = "更新商户")
public class UpdateMerchantRequest implements Form {

    private Long id;
    private String merchantName;

    /**
     * 商户编码：仅平台可改
     */
    private String merchantCode;
    private String logo;
    private String banner;
    private String description;
    private String contactName;
    private String contactPhone;

    /**
     * 营业状态：仅平台可改
     */
    private Integer status;

    @Override
    public void validate() {
        I18N.assertTrue(id != null, "商户ID不能为空");
        if (merchantCode != null && !merchantCode.isBlank()) {
            I18N.assertTrue(merchantCode.matches("^[A-Z0-9_]+$"), "商户编码只允许大写字母、数字和下划线");
        }
        if (contactPhone != null && !contactPhone.isBlank()) {
            I18N.assertTrue(contactPhone.matches("^1[3-9]\\d{9}$"), "联系电话格式错误");
        }
    }
}
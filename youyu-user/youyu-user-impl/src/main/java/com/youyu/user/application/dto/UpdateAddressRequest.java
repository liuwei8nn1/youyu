package com.youyu.user.application.dto;

import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

/**
 * 更新收货地址请求
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Data
@CheckForm(label = "更新收货地址")
public class UpdateAddressRequest implements Form {

    private String addressId;
    private String receiverName;
    private String receiverPhone;
    private String province;
    private String city;
    private String district;
    private String detailAddress;
    private String label;

    @Override
    public void validate() {
        I18N.assertTrue(addressId != null && !addressId.isBlank(), "地址ID不能为空");
        I18N.assertTrue(addressId != null && addressId.matches("\\d+"), "地址ID格式错误");
        if (receiverPhone != null && !receiverPhone.isBlank()) {
            I18N.assertTrue(receiverPhone.matches("^1[3-9]\\d{9}$"), "收货人电话格式错误");
        }
    }
}
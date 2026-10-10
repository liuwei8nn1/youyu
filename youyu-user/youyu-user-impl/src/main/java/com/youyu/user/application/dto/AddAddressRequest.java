package com.youyu.user.application.dto;

import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

/**
 * 添加收货地址请求
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Data
@CheckForm(label = "添加收货地址")
public class AddAddressRequest implements Form {

    private String receiverName;
    private String receiverPhone;
    private String province;
    private String city;
    private String district;
    private String detailAddress;
    private String zipCode;
    private Integer isDefault;
    private String label;

    @Override
    public void validate() {
        I18N.assertTrue(receiverName != null && !receiverName.isBlank(), "收货人姓名不能为空");
        I18N.assertTrue(receiverPhone != null && !receiverPhone.isBlank(), "收货人电话不能为空");
        I18N.assertTrue(receiverPhone != null && receiverPhone.matches("^1[3-9]\\d{9}$"), "收货人电话格式错误");
        I18N.assertTrue(province != null && !province.isBlank(), "省份不能为空");
        I18N.assertTrue(city != null && !city.isBlank(), "城市不能为空");
        I18N.assertTrue(district != null && !district.isBlank(), "区/县不能为空");
        I18N.assertTrue(detailAddress != null && !detailAddress.isBlank(), "详细地址不能为空");
    }
}
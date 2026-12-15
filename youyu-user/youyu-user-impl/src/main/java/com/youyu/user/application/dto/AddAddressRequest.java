package com.youyu.user.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.user.api.constant.UserI18nKey;
import lombok.Data;

/**
 * 添加收货地址请求
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Data
@CheckForm
@Schema(description = "添加收货地址请求")
public class AddAddressRequest implements Form {

    @Schema(description = "收货人姓名")
    private String receiverName;
    @Schema(description = "收货人电话")
    private String receiverPhone;
    @Schema(description = "省份")
    private String province;
    @Schema(description = "城市")
    private String city;
    @Schema(description = "区/县")
    private String district;
    @Schema(description = "详细地址")
    private String detailAddress;
    @Schema(description = "邮政编码")
    private String zipCode;
    @Schema(description = "是否默认地址（1-是 0-否）")
    private Integer isDefault;
    @Schema(description = "地址标签（如「家」「公司」）")
    private String label;

    @Override
    public void validate() {
        AssertParam.assertTrue(receiverName != null && !receiverName.isBlank(), UserI18nKey.ADDRESS_RECEIVER_REQUIRED);
        AssertParam.assertTrue(receiverPhone != null && !receiverPhone.isBlank(), UserI18nKey.ADDRESS_PHONE_REQUIRED);
        AssertParam.assertTrue(receiverPhone != null && receiverPhone.matches("^1[3-9]\\d{9}$"), UserI18nKey.ADDRESS_PHONE_INVALID);
        AssertParam.assertTrue(province != null && !province.isBlank(), UserI18nKey.ADDRESS_PROVINCE_REQUIRED);
        AssertParam.assertTrue(city != null && !city.isBlank(), UserI18nKey.ADDRESS_CITY_REQUIRED);
        AssertParam.assertTrue(district != null && !district.isBlank(), UserI18nKey.ADDRESS_DISTRICT_REQUIRED);
        AssertParam.assertTrue(detailAddress != null && !detailAddress.isBlank(), UserI18nKey.ADDRESS_DETAIL_REQUIRED);
    }
}
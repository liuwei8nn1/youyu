package com.youyu.user.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.youyu.common.i18n.I18N;
import com.youyu.common.i18n.AssertParam;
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
        AssertParam.assertTrue(receiverName != null && !receiverName.isBlank(), "收货人姓名不能为空");
        AssertParam.assertTrue(receiverPhone != null && !receiverPhone.isBlank(), "收货人电话不能为空");
        AssertParam.assertTrue(receiverPhone != null && receiverPhone.matches("^1[3-9]\\d{9}$"), "收货人电话格式错误");
        AssertParam.assertTrue(province != null && !province.isBlank(), "省份不能为空");
        AssertParam.assertTrue(city != null && !city.isBlank(), "城市不能为空");
        AssertParam.assertTrue(district != null && !district.isBlank(), "区/县不能为空");
        AssertParam.assertTrue(detailAddress != null && !detailAddress.isBlank(), "详细地址不能为空");
    }
}
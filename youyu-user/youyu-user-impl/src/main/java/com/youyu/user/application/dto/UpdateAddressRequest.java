package com.youyu.user.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.user.api.constant.UserI18nKey;
import lombok.Data;

/**
 * 更新收货地址请求
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Data
@CheckForm
@Schema(description = "更新收货地址请求")
public class UpdateAddressRequest implements Form {

    /** 地址ID（接口路径扁平化后由请求体携带，不再走路径变量） */
    @Schema(description = "地址ID")
    private Long addressId;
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
    @Schema(description = "地址标签（如「家」「公司」）")
    private String label;

    @Override
    public void validate() {
        AssertParam.assertTrue(addressId != null, UserI18nKey.ADDRESS_ID_REQUIRED);
        if (receiverPhone != null && !receiverPhone.isBlank()) {
            AssertParam.assertTrue(receiverPhone.matches("^1[3-9]\\d{9}$"), UserI18nKey.ADDRESS_PHONE_INVALID);
        }
    }
}
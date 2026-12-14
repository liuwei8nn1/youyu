package com.youyu.order.domain.model;

import com.youyu.order.api.constant.OrderI18nKey;
import lombok.Getter;
import lombok.Builder;

import java.io.Serial;
import java.io.Serializable;
import com.youyu.common.i18n.AssertParam;

/**
 * 收货地址值对象
 * 作为订单的快照，保存下单时的地址信息
 * 这是一个值对象，不具有独立的生命周期
 */
@Getter
public class ShippingAddress implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private String receiverName;
    private String receiverPhone;
    private String province;
    private String city;
    private String district;
    private String detailAddress;
    private String zipCode;

    public ShippingAddress() {
    }

    /**
     * 创建收货地址值对象
     */
    @Builder
    public static ShippingAddress create(String receiverName, String receiverPhone,
                                        String province, String city, String district,
                                        String detailAddress, String zipCode) {
        AssertParam.assertTrue(receiverName != null && !receiverName.trim().isEmpty(), OrderI18nKey.ORDER_RECEIVER_REQUIRED);
        AssertParam.assertTrue(receiverPhone != null && receiverPhone.matches("^1[3-9]\\d{9}$"),
                OrderI18nKey.ORDER_RECEIVER_PHONE_INVALID);
        AssertParam.assertTrue(province != null && !province.trim().isEmpty(), OrderI18nKey.ORDER_PROVINCE_REQUIRED);
        AssertParam.assertTrue(city != null && !city.trim().isEmpty(), OrderI18nKey.ORDER_CITY_REQUIRED);
        AssertParam.assertTrue(district != null && !district.trim().isEmpty(), OrderI18nKey.ORDER_DISTRICT_REQUIRED);
        AssertParam.assertTrue(detailAddress != null && !detailAddress.trim().isEmpty(), OrderI18nKey.ORDER_DETAIL_REQUIRED);

        ShippingAddress address = new ShippingAddress();
        address.receiverName = receiverName;
        address.receiverPhone = receiverPhone;
        address.province = province;
        address.city = city;
        address.district = district;
        address.detailAddress = detailAddress;
        address.zipCode = zipCode;
        return address;
    }

    /**
     * 获取完整地址
     */
    public String getFullAddress() {
        return province + city + district + detailAddress;
    }
}

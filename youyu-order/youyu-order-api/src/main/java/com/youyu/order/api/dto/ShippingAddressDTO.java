package com.youyu.order.api.dto;

import lombok.Data;

import java.io.Serializable;

/** 下单时固定的收货地址快照，订单消息不依赖用户服务的可变地址。 */
@Data
public class ShippingAddressDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 收货人姓名 */
    private String receiverName;
    /** 收货人手机号 */
    private String receiverPhone;
    /** 省份 */
    private String province;
    /** 城市 */
    private String city;
    /** 区县 */
    private String district;
    /** 详细地址 */
    private String detailAddress;
    /** 邮编 */
    private String zipCode;
}

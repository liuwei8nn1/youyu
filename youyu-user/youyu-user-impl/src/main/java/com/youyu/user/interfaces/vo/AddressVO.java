package com.youyu.user.interfaces.vo;

import lombok.Data;

@Data
public class AddressVO {
    private String id;
    private String userId;
    private String receiverName;
    private String receiverPhone;
    private String province;
    private String city;
    private String district;
    private String detailAddress;
    private String zipCode;
    private Integer isDefault;
    private String label;
}
package com.youyu.user.domain.command;

/**
 * 更新收货地址参数。
 */
public record UpdateAddressCmd(String receiverName,
                               String receiverPhone,
                               String province,
                               String city,
                               String district,
                               String detailAddress,
                               String label) {
}

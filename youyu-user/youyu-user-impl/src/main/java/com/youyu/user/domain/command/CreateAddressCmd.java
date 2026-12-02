package com.youyu.user.domain.command;

/**
 * 创建收货地址参数。
 */
public record CreateAddressCmd(Long userId,
                               String receiverName,
                               String receiverPhone,
                               String province,
                               String city,
                               String district,
                               String detailAddress,
                               String zipCode,
                               Integer isDefault,
                               String label) {
}

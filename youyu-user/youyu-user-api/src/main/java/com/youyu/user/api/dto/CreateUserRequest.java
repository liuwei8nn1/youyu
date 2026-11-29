package com.youyu.user.api.dto;

import lombok.Data;

/**
 * 创建用户请求DTO（供auth服务调用）
 */
@Data
public class CreateUserRequest {
    /** 用户ID（关联user_identity.id） */
    private Long userId;

    /** 用户名 */
    private String username;

    /** 昵称 */
    private String nickname;

    /** 手机号 */
    private String phone;

    /** 邮箱 */
    private String email;

    /**
     * 用户类型：1-customer（顾客）, 2-staff（员工）
     * <p>平台员工与商户员工都是 STAFF，由 {@link #merchantId} 区分归属
     */
    private Integer userType;

    /**
     * 所属商户ID
     * <p>0 表示平台员工；正整数表示商户员工；null 表示无商户归属
     */
    private Long merchantId;

    /**
     * 是否商户主账号
     * <p>主账号拥有所属商户的全部数据权限
     */
    private Boolean owner;

    public CreateUserRequest of(Long userId, String username, String nickname, String phone, String email, Integer userType, Long merchantId, Boolean owner) {
        CreateUserRequest dto = new CreateUserRequest();
        dto.setUserId(userId);
        dto.setUsername(username);
        dto.setNickname(nickname);
        dto.setPhone(phone);
        dto.setEmail(email);
        dto.setUserType(userType);
        dto.setMerchantId(merchantId);
        dto.setOwner(owner);
        return dto;
    }

}
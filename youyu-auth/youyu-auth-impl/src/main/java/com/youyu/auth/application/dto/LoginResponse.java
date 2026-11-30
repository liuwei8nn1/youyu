package com.youyu.auth.application.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 登录响应DTO
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LoginResponse {
    
    private String accessToken;   // Access Token
    private String refreshToken;  // Refresh Token
    private boolean remember;     // 是否"记住登录"（决定 Cookie 是否持久）
    private Long userId;
    private String username;
    private Integer userType;
    private List<String> roles;
    /** 是否必须先修改密码（初始密码 / 管理员重置后为 true） */
    private boolean mustChangePassword;
}

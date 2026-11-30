package com.youyu.auth.interfaces.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 登录响应视图对象
 * <p>
 * 面向前端展示，userId 使用 String 类型避免 JavaScript Number 丢失 Long 精度。
 *
 * @author LiuWei
 * @since 2026/9/29
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LoginVO {

    private String accessToken;
    private String refreshToken;
    private String userId;
    private String username;
    private Integer userType;
    private List<String> roles;
    /**
     * 是否必须先修改密码
     * <p>
     * true 时前端必须跳转到改密页，且服务端（网关）只放行改密相关接口。
     */
    private Boolean mustChangePassword;
}
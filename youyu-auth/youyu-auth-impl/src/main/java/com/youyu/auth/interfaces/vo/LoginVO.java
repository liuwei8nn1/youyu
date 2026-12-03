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
    /**
     * 所属商户ID：{@code "0"} = 平台员工，正整数 = 商户员工，{@code null} = 顾客
     * <p>
     * 与 {@code userId} 一样用 String，避免 JavaScript 丢 Long 精度。
     * 前端据此区分平台视角与商户视角 —— 不要再用「有没有某个权限码」反推，
     * 权限码是按角色授予的，平台角色也可能没配菜单管理。
     */
    private String merchantId;
    private List<String> roles;
    /**
     * 是否必须先修改密码
     * <p>
     * true 时前端必须跳转到改密页，且服务端（网关）只放行改密相关接口。
     */
    private Boolean mustChangePassword;
}
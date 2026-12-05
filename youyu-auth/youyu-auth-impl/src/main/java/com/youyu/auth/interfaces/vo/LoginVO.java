package com.youyu.auth.interfaces.vo;

import io.swagger.v3.oas.annotations.media.Schema;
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
@Schema(description = "登录响应视图对象")
public class LoginVO {

    @Schema(description = "访问令牌")
    private String accessToken;
    @Schema(description = "刷新令牌（Web 场景返回 null，走 HttpOnly Cookie）")
    private String refreshToken;
    @Schema(description = "用户ID")
    private String userId;
    @Schema(description = "用户名")
    private String username;
    @Schema(description = "用户类型（0-未知 1-顾客 2-员工）", allowableValues = {"0", "1", "2"})
    private Integer userType;
    /**
     * 所属商户ID：{@code "0"} = 平台员工，正整数 = 商户员工，{@code null} = 顾客
     * <p>
     * 与 {@code userId} 一样用 String，避免 JavaScript 丢 Long 精度。
     * 前端据此区分平台视角与商户视角 —— 不要再用「有没有某个权限码」反推，
     * 权限码是按角色授予的，平台角色也可能没配菜单管理。
     */
    @Schema(description = "所属商户ID（“0“=平台，正整数=商户，null=顾客）")
    private String merchantId;
    @Schema(description = "角色编码列表")
    private List<String> roles;
    /**
     * 是否必须先修改密码
     * <p>
     * true 时前端必须跳转到改密页，且服务端（网关）只放行改密相关接口。
     */
    @Schema(description = "是否必须先修改密码")
    private Boolean mustChangePassword;
}
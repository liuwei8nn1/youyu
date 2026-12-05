package com.youyu.auth.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 刷新 Token 请求
 * <p>
 * App / 第三方：refreshToken 走请求体（不放 query，避免进入 URL、历史和代理日志）。
 * Web：refreshToken 在 HttpOnly Cookie 中，请求体可以为空。
 */
@Data
@Schema(description = "刷新 Token 请求")
public class RefreshTokenRequest {

    /** 刷新令牌（Web 场景为空，从 Cookie 读取） */
    @Schema(description = "刷新令牌（Web 场景为空，从 Cookie 读取）")
    private String refreshToken;
}

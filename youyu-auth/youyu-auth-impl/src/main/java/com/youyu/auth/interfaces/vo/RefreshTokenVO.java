package com.youyu.auth.interfaces.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RefreshTokenVO {
    @Schema(description = "访问令牌")
    private String accessToken;
    @Schema(description = "刷新令牌（Web 场景为 null，走 Cookie）")
    private String refreshToken;
}
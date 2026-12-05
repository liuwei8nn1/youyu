package com.youyu.user.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 用户列表查询条件（Web 入参）
 */
@Data
@Schema(description = "用户列表查询条件（Web 入参）")
public class UserQueryRequest {

    /** 用户名 */
    @Schema(description = "登录用户名")
    private String username;

    /** 手机号 */
    @Schema(description = "手机号")
    private String phone;
}

package com.youyu.auth.interfaces.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 登录日志视图对象（管理端）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "登录日志视图对象（管理端）")
public class LoginLogVO {

    @Schema(description = "日志ID")
    private String id;
    @Schema(description = "登录身份ID")
    private String identityId;
    @Schema(description = "用户ID")
    private String userId;
    @Schema(description = "登录名")
    private String username;
    @Schema(description = "用户类型（0-未知 1-顾客 2-员工）", allowableValues = {"0", "1", "2"})
    private Integer userType;
    @Schema(description = "登录类型")
    private String loginType;
    /** 终端类型 code（见 TerminalType） */
    @Schema(description = "终端类型 code")
    private String clientType;
    @Schema(description = "是否登录成功")
    private Boolean success;
    @Schema(description = "失败原因")
    private String failReason;
    @Schema(description = "登录IP")
    private String ip;
    @Schema(description = "浏览器 UA")
    private String userAgent;
    @Schema(description = "登录时间")
    private LocalDateTime loginTime;
}

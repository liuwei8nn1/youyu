package com.youyu.auth.interfaces.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 在线用户视图对象（管理端）
 * <p>
 * 一行 = 一个已登录设备，{@code identityId} / {@code userId} / {@code deviceId}
 * 用 String 避免 JavaScript Number 丢精度。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "在线用户视图对象（管理端）")
public class OnlineUserVO {

    /** 用户身份ID（yy_user_identity.id） */
    @Schema(description = "登录身份ID")
    private String identityId;
    /** 业务用户ID（员工=employeeId，顾客=身份ID） */
    @Schema(description = "业务用户ID（员工=employeeId，顾客=身份ID）")
    private String userId;
    @Schema(description = "登录用户名")
    private String username;
    @Schema(description = "用户类型（0-未知 1-顾客 2-员工）", allowableValues = {"0", "1", "2"})
    private Integer userType;
    /** 设备记录ID（yy_user_device.id），强制下线用 */
    @Schema(description = "设备记录ID（yy_user_device.id），强制下线用")
    private String deviceId;
    @Schema(description = "设备名称")
    private String deviceName;
    /** 终端类型 code（见 TerminalType），客户端上报 */
    @Schema(description = "终端类型 code（见 TerminalType），客户端上报")
    private String clientType;
    @Schema(description = "操作系统")
    private String os;
    @Schema(description = "浏览器")
    private String browser;
    @Schema(description = "登录IP")
    private String ip;
    /** 原始 UA（列表里放不下，前端用 tooltip 展示，排查伪端/异常登录时看） */
    @Schema(description = "原始 UA（列表里放不下，前端用 tooltip 展示，排查伪端/异常登录时看）")
    private String userAgent;
    @Schema(description = "登录时间")
    private LocalDateTime loginTime;
    /** 最近活跃时间（毫秒时间戳），无 presence 时为空 */
    @Schema(description = "最近活跃时间（毫秒时间戳），无 presence 时为空")
    private Long lastActiveTime;
    /** presence 是否存在：true 表示 15 分钟内活跃过 */
    @Schema(description = "presence 是否存在：true 表示 15 分钟内活跃过")
    private Boolean online;
}

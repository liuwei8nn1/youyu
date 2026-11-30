package com.youyu.auth.interfaces.vo;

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
public class OnlineUserVO {

    /** 用户身份ID（yy_user_identity.id） */
    private String identityId;
    /** 业务用户ID（员工=employeeId，顾客=身份ID） */
    private String userId;
    private String username;
    private Integer userType;
    /** 设备记录ID（yy_user_device.id），强制下线用 */
    private String deviceId;
    private String deviceName;
    /** 终端类型 code（见 TerminalType），客户端上报 */
    private String clientType;
    private String os;
    private String browser;
    private String ip;
    /** 原始 UA（列表里放不下，前端用 tooltip 展示，排查伪端/异常登录时看） */
    private String userAgent;
    private LocalDateTime loginTime;
    /** 最近活跃时间（毫秒时间戳），无 presence 时为空 */
    private Long lastActiveTime;
    /** presence 是否存在：true 表示 15 分钟内活跃过 */
    private Boolean online;
}

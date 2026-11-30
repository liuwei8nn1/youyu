package com.youyu.auth.interfaces.vo;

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
public class LoginLogVO {

    private String id;
    private String identityId;
    private String userId;
    private String username;
    private Integer userType;
    private String loginType;
    /** 终端类型 code（见 TerminalType） */
    private String clientType;
    private Boolean success;
    private String failReason;
    private String ip;
    private String userAgent;
    private LocalDateTime loginTime;
}

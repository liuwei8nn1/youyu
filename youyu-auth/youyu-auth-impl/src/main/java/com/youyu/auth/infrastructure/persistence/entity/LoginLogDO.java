package com.youyu.auth.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 登录日志数据对象 - 对应 yy_login_log
 * <p>
 * 只增不改不删（无 update_time / delete_time），所以不继承 BaseDO。
 */
@Data
@TableName("yy_login_log")
public class LoginLogDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 用户身份ID（用户不存在时为空） */
    private Long identityId;

    /** 业务用户ID（员工=employeeId，顾客=身份ID） */
    private Long userId;

    /** 登录名（手机号/邮箱登录时为脱敏后的凭证） */
    private String username;

    /** 用户类型：1-顾客 2-员工 */
    private Integer userType;

    /** 登录方式：USERNAME / PHONE / EMAIL */
    private String loginType;

    /** 终端类型 code（见 TerminalType），客户端上报 */
    private String clientType;

    /** 是否成功 */
    private Boolean success;

    /** 失败原因（成功时为空） */
    private String failReason;

    /** 客户端 IP */
    private String ip;

    /** User-Agent */
    private String userAgent;

    /** 设备唯一标识 */
    private String deviceUniqueId;

    /** 登录时间 */
    private LocalDateTime loginTime;

    public static final String IDENTITY_ID = "identity_id";
    public static final String USERNAME = "username";
    public static final String IP = "ip";
    public static final String SUCCESS = "success";
    public static final String LOGIN_TIME = "login_time";
    public static final String CLIENT_TYPE = "client_type";
}

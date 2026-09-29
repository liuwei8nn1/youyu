package com.youyu.auth.interfaces.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 设备信息视图对象
 * <p>
 * 面向前端展示，id/deviceId 使用 String 类型避免 JavaScript Number 丢失 Long 精度。
 *
 * @author LiuWei
 * @since 2026/9/29
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DeviceInfoVO {

    private String id;
    private String deviceId;
    private String deviceName;
    private String os;
    private String browser;
    private String ip;
    private LocalDateTime loginTime;
    private Integer status;
}
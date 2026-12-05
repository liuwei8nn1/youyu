package com.youyu.auth.interfaces.vo;

import io.swagger.v3.oas.annotations.media.Schema;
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
@Schema(description = "设备信息视图对象")
public class DeviceInfoVO {

    @Schema(description = "设备记录ID")
    private String id;
    @Schema(description = "设备唯一ID")
    private String deviceId;
    @Schema(description = "设备名称")
    private String deviceName;
    @Schema(description = "操作系统")
    private String os;
    @Schema(description = "浏览器")
    private String browser;
    @Schema(description = "登录IP")
    private String ip;
    @Schema(description = "登录时间")
    private LocalDateTime loginTime;
    @Schema(description = "设备状态（0-禁用 1-启用）", allowableValues = {"0", "1"})
    private Integer status;
}
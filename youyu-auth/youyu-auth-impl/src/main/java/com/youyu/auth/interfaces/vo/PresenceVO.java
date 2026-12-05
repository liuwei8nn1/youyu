package com.youyu.auth.interfaces.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 用户在线状态视图对象
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "用户在线状态视图对象")
public class PresenceVO {

    @Schema(description = "设备记录ID")
    private String deviceId;
    @Schema(description = "服务器时间戳（毫秒）")
    private long timestamp;
}

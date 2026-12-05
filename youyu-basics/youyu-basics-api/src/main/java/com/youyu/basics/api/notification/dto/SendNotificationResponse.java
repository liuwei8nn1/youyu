package com.youyu.basics.api.notification.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 发送通知响应
 */
@Data
@Schema(description = "发送通知响应")
public class SendNotificationResponse {
    /** 消息ID */
    @Schema(description = "消息ID")
    private String messageId;
    
    /** 是否发送成功 */
    @Schema(description = "是否发送成功")
    private Boolean success;
    
    /** 失败原因（如果失败） */
    @Schema(description = "失败原因（如果失败）")
    private String failReason;
}

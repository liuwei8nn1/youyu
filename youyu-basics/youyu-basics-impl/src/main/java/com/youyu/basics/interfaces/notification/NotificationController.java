package com.youyu.basics.interfaces.notification;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.youyu.basics.api.notification.NotificationServiceApi;
import com.youyu.basics.api.notification.dto.SendNotificationRequest;
import com.youyu.basics.api.notification.dto.SendNotificationResponse;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 通知服务 REST 接口
 * <p>
 * <b>不要加 {@code @Permission}</b>：整类是 {@code NotificationFeignClient} 的 Feign 入口。
 * 用户查自己通知等对外需求请另开 Controller。
 */
@Tag(name = "通知", description = "通知服务接口")
@RestController
@RequestMapping("/internal/notifications")
public class NotificationController implements NotificationServiceApi {
    
    @Override
    @Operation(summary = "发送通知")
    @PostMapping("/send")
    public SendNotificationResponse sendNotification(@RequestBody SendNotificationRequest request) {
        // TODO: 实现发送通知逻辑
        return new SendNotificationResponse();
    }
    
    @Override
    @Operation(summary = "批量发送通知")
    @PostMapping("/batch-send")
    public List<SendNotificationResponse> batchSendNotifications(
            @RequestBody List<SendNotificationRequest> requests) {
        // TODO: 实现批量发送通知逻辑
        return List.of();
    }
}
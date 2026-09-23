package com.youyu.order.interfaces.listener;

import com.alibaba.fastjson2.JSON;
import com.youyu.framework.context.Env;
import com.youyu.framework.mq.core.annotation.MqConsumer;
import com.youyu.framework.mq.core.annotation.MqHandler;
import com.youyu.order.api.dto.SeckillOrderMessage;
import com.youyu.order.application.service.OrderApplicationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 秒杀订单消息消费者（接口层）
 * <p>
 * 职责：
 * 1. 监听秒杀订单消息
 * 2. 调用订单服务创建订单
 * 3. 消费异常由框架层自动触发重试
 */
@Slf4j
@Component
@MqConsumer(group = "seckill-order-consumer-group", maxRetryAttempts = 2)
@RequiredArgsConstructor
public class SeckillOrderConsumer {

    private final OrderApplicationService orderApplicationService;

    @MqHandler(topic = "seckill-order-topic", tag = "create-order")
    public void handle(String message) {
        log.info("收到秒杀订单消息: {}", message);

        // 仅开发环境启用 MQ 链路验证：带 "test" 字段的是测试消息，跳过业务逻辑直接 ACK
        if (Env.inDev() && message.contains("\"test\"")) {
            log.info("[MQ-TEST] 测试消息，跳过业务处理，直接 ACK payload={}", message);
            return;
        }

        // 解析消息
        SeckillOrderMessage seckillMessage = JSON.parseObject(message, SeckillOrderMessage.class);

        // 创建订单
        orderApplicationService.createSeckillOrder(
            seckillMessage.getUserId(),
            seckillMessage.getProductId(),
            seckillMessage.getQuantity(),
            seckillMessage.getAmount(),
            seckillMessage.getActivityId()
        );

        log.info("秒杀订单创建成功，orderId: {}", seckillMessage.getOrderId());
    }
}

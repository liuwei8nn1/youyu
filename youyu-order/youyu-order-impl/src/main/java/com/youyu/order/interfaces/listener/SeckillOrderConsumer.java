package com.youyu.order.interfaces.listener;

import com.alibaba.fastjson2.JSON;
import com.youyu.framework.context.Env;
import com.youyu.framework.context.MerchantContextHolder;
import com.youyu.framework.mq.core.annotation.MqConsumer;
import com.youyu.framework.mq.core.annotation.MqHandler;
import com.youyu.order.api.dto.SeckillOrderMessage;
import com.youyu.order.application.service.OrderApplicationService;
import com.youyu.order.domain.command.SeckillOrderCreateCmd;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import jakarta.annotation.Resource;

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
public class SeckillOrderConsumer {

    @Resource
    private OrderApplicationService orderApplicationService;
    @MqHandler(topic = "seckill-order-topic", tag = "create-order")
    public void handle(String message) {
        log.info("收到秒杀订单消息: {}", message);

        // MQ 消费线程没有登录上下文（UserContextHolder 为 UserInfo.EMPTY）。
        // 这里的消息体已带 userId / productId，可定位到具体订单，无需用户身份；
        // 显式声明平台作用域以通过 MerchantScopedRepositoryImpl 的 fail closed 校验。
        MerchantContextHolder.runAsPlatform(() -> doHandle(message));
    }

    private void doHandle(String message) {
        // 仅开发环境启用 MQ 链路验证：带 "test" 字段的是测试消息，跳过业务逻辑直接 ACK
        if (Env.inDev() && message.contains("\"test\"")) {
            log.info("[MQ-TEST] 测试消息，跳过业务处理，直接 ACK payload={}", message);
            return;
        }

        // 解析消息
        SeckillOrderMessage seckillMessage = JSON.parseObject(message, SeckillOrderMessage.class);

        // 创建订单
        orderApplicationService.createSeckillOrder(SeckillOrderCreateCmd.builder()
            .userId(seckillMessage.getUserId())
            .productId(seckillMessage.getProductId())
            .quantity(seckillMessage.getQuantity())
            .amount(seckillMessage.getAmount())
            .activityId(seckillMessage.getActivityId())
            .build());

        log.info("秒杀订单创建成功，orderId: {}", seckillMessage.getOrderId());
    }
}

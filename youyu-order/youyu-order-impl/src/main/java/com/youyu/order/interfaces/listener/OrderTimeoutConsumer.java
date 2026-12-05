package com.youyu.order.interfaces.listener;

import com.alibaba.fastjson2.JSON;
import com.youyu.framework.context.Env;
import com.youyu.framework.context.MerchantContextHolder;
import com.youyu.framework.mq.core.annotation.MqConsumer;
import com.youyu.framework.mq.core.annotation.MqHandler;
import com.youyu.order.api.dto.SeckillOrderTimeoutMessage;
import com.youyu.order.application.service.OrderApplicationService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import jakarta.annotation.Resource;

/**
 * 订单超时未支付消费者（接口层）
 * <p>
 * 职责：
 * 1. 监听订单超时未支付消息（支持普通订单和秒杀订单）
 * 2. 调用应用层服务处理订单超时逻辑
 */
@Slf4j
@Component
@MqConsumer(group = "order-timeout-consumer-group", maxRetryAttempts = 2)
public class OrderTimeoutConsumer {

    @Resource
    private OrderApplicationService orderApplicationService;
    @MqHandler(topic = "order-timeout-topic", tag = "timeout")
    public void handle(String message) {
        log.info("收到订单超时未支付消息: {}", message);

        // 仅开发环境启用 MQ 链路验证（生产环境这些测试分支一律不生效）：
        if (Env.inDev()) {
            // 带 "fail":true 标记的消息，故意抛异常触发重试→死信链路
            if (message.contains("\"fail\":true")) {
                throw new RuntimeException("[MQ-TEST] 模拟消费失败，触发重试→死信链路: " + message);
            }
            // 带 "test" 字段的是测试消息，跳过业务逻辑直接 ACK
            if (message.contains("\"test\"")) {
                log.info("[MQ-TEST] 测试消息，跳过业务处理，直接 ACK payload={}", message);
                return;
            }
        }

        // 解析消息
        SeckillOrderTimeoutMessage timeoutMessage = JSON.parseObject(message, SeckillOrderTimeoutMessage.class);

        // MQ 消费线程没有登录上下文，必须按消息里的商户号恢复作用域（仓储会继续加 merchant_id）。
        // merchantId 是生产消息时必填的契约字段，缺失说明生产者有 bug ——
        // runAsMerchant 会直接抛「merchantId 不能为空」→ 重试/死信，不降级平台（降级等于放弃数据边界）
        MerchantContextHolder.runAsMerchant(timeoutMessage.getMerchantId(), () -> doHandle(timeoutMessage));
    }

    private void doHandle(SeckillOrderTimeoutMessage timeoutMessage) {
        // 调用应用层服务处理订单超时（包含订单状态更新和库存回滚）
        orderApplicationService.handleOrderTimeout(timeoutMessage);

        log.info("订单超时处理成功，orderId: {}, orderType: {}",
            timeoutMessage.getOrderId(), timeoutMessage.getOrderType());
    }
}

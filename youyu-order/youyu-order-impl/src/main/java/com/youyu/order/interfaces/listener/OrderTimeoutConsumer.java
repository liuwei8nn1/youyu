package com.youyu.order.interfaces.listener;

import com.alibaba.fastjson2.JSON;
import com.youyu.order.api.dto.SeckillOrderTimeoutMessage;
import com.youyu.order.application.service.OrderApplicationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 订单超时未支付消费者（接口层）
 * <p>
 * 职责：
 * 1. 监听订单超时未支付消息（支持普通订单和秒杀订单）
 * 2. 调用应用层服务处理订单超时逻辑
 * <p>
 * 订阅关系说明（与 {@code OrderTimeoutMessageProducer} 一一对应）：
 * - topic：订单超时主题，一个 topic 可承载多类事件
 * - selectorExpression：RocketMQ 的订阅过滤表达式（Tag 过滤），由 broker 侧过滤，
 *   不匹配的消息不会下发给本消费组；默认值 "*" 表示收该 topic 全量消息，
 *   多个 Tag 可写成 "timeout || cancel"。此处 "timeout" 对应生产端 destination
 *   "order-timeout-topic:timeout" 中的 tag，两者不一致会收不到消息且无任何报错
 * - maxReconsumeTimes：消费失败后的重投次数，超过后进死信队列（%DLQ%消费组名）
 */
@Slf4j
@Component
@RocketMQMessageListener(
    topic = "order-timeout-topic",
    consumerGroup = "order-timeout-consumer-group",
    // Tag 过滤：只消费 tag 为 timeout 的消息，需与生产端 destination 的 tag 保持一致
    selectorExpression = "timeout",
    maxReconsumeTimes = 3  // 最大重试次数（包括首次消费），超过后进入死信队列
)
@RequiredArgsConstructor
public class OrderTimeoutConsumer implements RocketMQListener<String> {

    private final OrderApplicationService orderApplicationService;

    @Override
    public void onMessage(String message) {
        log.info("收到订单超时未支付消息: {}", message);
        
        try {
            // 解析消息
            SeckillOrderTimeoutMessage timeoutMessage = JSON.parseObject(message, SeckillOrderTimeoutMessage.class);
            
            // 调用应用层服务处理订单超时（包含订单状态更新和库存回滚）
            orderApplicationService.handleOrderTimeout(timeoutMessage);
            
            log.info("订单超时处理成功，orderId: {}, orderType: {}", 
                timeoutMessage.getOrderId(), timeoutMessage.getOrderType());
            
        } catch (Exception e) {
            log.error("订单超时处理失败，message: {}", message, e);
            // 抛出异常，触发 MQ 重试机制
            throw new RuntimeException("订单超时处理失败", e);
        }
    }
}

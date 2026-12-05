package com.youyu.order.infrastructure.messaging;

import com.alibaba.fastjson2.JSON;
import com.youyu.framework.mq.core.MqDelayLevelConverter;
import com.youyu.framework.mq.core.YouYuMqTemplate;
import com.youyu.order.api.dto.SeckillOrderTimeoutMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import jakarta.annotation.Resource;

/**
 * 订单超时延时消息生产者（基础设施层）
 * <p>
 * 职责：
 * 1. 发送订单超时延时消息到 MQ（使用 YouYuMqTemplate，框架内置补偿表兜底）
 * 2. 由订单超时消费者处理超时逻辑
 */
@Slf4j
@Component
public class OrderTimeoutMessageProducer {

    /** 框架层提供的 MQ 模板，自动处理发送失败补偿 */
    @Resource
    private YouYuMqTemplate youYuMqTemplate;
    /** Topic：订单超时主题 */
    private static final String ORDER_TIMEOUT_TOPIC = "order-timeout-topic";
    /** Tag：消息标签 */
    private static final String TIMEOUT_TAG = "timeout";

    /**
     * 发送订单超时延时消息
     *
     * @param delayLevel 延时级别（1-18），默认 9 对应 5 分钟
     */
    public void sendOrderTimeoutMessage(Long orderId, Long userId, Long merchantId, Long productId,
                                         Integer quantity, String orderType,
                                         Long activityId, int delayLevel) {
        SeckillOrderTimeoutMessage timeoutMessage = new SeckillOrderTimeoutMessage(
            orderId, userId, merchantId, productId, quantity, orderType, activityId
        );

        String messageBody = JSON.toJSONString(timeoutMessage);
        long delayMillis = MqDelayLevelConverter.toMillis(delayLevel);
        // ✅ topic / tag / delay 三个概念独立传递（禁止拼接 destination）
        youYuMqTemplate.sendDelay(ORDER_TIMEOUT_TOPIC, TIMEOUT_TAG, messageBody, delayMillis);

        log.info("订单超时延时消息发送成功，orderId: {}, orderType: {}, merchantId: {}, delayLevel: {}",
            orderId, orderType, merchantId, delayLevel);
    }

    /** 发送订单超时延时消息（默认 5 分钟，delayLevel = 9） */
    public void sendOrderTimeoutMessage(Long orderId, Long userId, Long merchantId, Long productId,
                                         Integer quantity, String orderType, Long activityId) {
        sendOrderTimeoutMessage(orderId, userId, merchantId, productId, quantity, orderType, activityId, 9);
    }
}

package com.youyu.seckill.infrastructure.messaging;

import com.alibaba.fastjson2.JSON;
import com.youyu.common.model.SnowflakeIdGenerator;
import com.youyu.framework.mq.core.YouYuMqTemplate;
import com.youyu.order.api.dto.SeckillOrderMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * 秒杀订单消息生产者（基础设施层）
 * <p>
 * 职责：
 * 1. 发送秒杀订单消息到 MQ（使用 YouYuMqTemplate，框架内置补偿表兜底）
 * 2. 支持异步发送模式（高性能）
 * 3. 发送失败自动记录到补偿表，由框架层的定时任务重试
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SeckillOrderMessageProducer {

    private final SnowflakeIdGenerator snowflakeIdGenerator;
    
    /**
     * 框架层提供的 MQ 模板
     * 自动处理消息发送失败时的补偿逻辑
     */
    private final YouYuMqTemplate youYuMqTemplate;

    /**
     * Topic：秒杀订单主题
     */
    private static final String TOPIC = "seckill-order-topic";

    /**
     * Tag：消息标签
     */
    private static final String TAG = "create-order";

    /**
     * 生成订单ID
     *
     * @return 订单ID
     */
    public String generateOrderId() {
        return String.valueOf(snowflakeIdGenerator.nextId());
    }

    /**
     * 发送秒杀订单消息（高性能异步）
     * <p>
     * 注意：
     * - MQ 发送失败时不回滚库存（避免少卖）
     * - 失败消息自动记录到补偿表，由框架层的定时任务重试
     *
     * @param orderId    订单ID
     * @param userId     用户ID
     * @param productId  商品ID
     * @param quantity   购买数量
     * @param amount     订单金额
     * @param activityId 活动ID
     */
    public void send(String orderId, Long userId, Long productId, Integer quantity, BigDecimal amount, Long activityId) {
        SeckillOrderMessage message = new SeckillOrderMessage(orderId, userId, productId, quantity, amount, activityId);
        String messageBody = JSON.toJSONString(message);

        youYuMqTemplate.send(TOPIC, TAG, messageBody);
        log.info("秒杀订单消息发送成功，orderId: {}, activityId: {}", orderId, activityId);
    }
}

package com.youyu.seckill.infrastructure.messaging;

import com.alibaba.fastjson2.JSON;
import com.youyu.common.model.SnowflakeIdGenerator;
import com.youyu.framework.mq.core.YouYuMqTemplate;
import com.youyu.order.api.dto.SeckillOrderMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import jakarta.annotation.Resource;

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
public class SeckillOrderMessageProducer {

    @Resource
    private SnowflakeIdGenerator snowflakeIdGenerator;
    /**
     * 框架层提供的 MQ 模板
     * 自动处理消息发送失败时的补偿逻辑
     */
    @Resource
    private YouYuMqTemplate youYuMqTemplate;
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
     * {@code YouYuMqTemplate#send} 失败时会写补偿表并<b>正常返回</b>，由框架补偿任务重发 ——
     * 这种「发送失败」调用方感知不到，也不会回滚 Redis 库存（消息最终会到）。
     * 只有连补偿记录都写不进去时才会抛异常，此时消息确实没出去，调用方才回滚库存。
     *
     * @param message 订单信息及接受抢购时固定的地址快照
     */
    public void send(SeckillOrderMessage message) {
        String messageBody = JSON.toJSONString(message);

        youYuMqTemplate.send(TOPIC, TAG, messageBody);
        log.info("秒杀订单消息发送成功，orderId: {}, activityId: {}", message.getOrderId(), message.getActivityId());
    }
}

package com.youyu.order.infrastructure.messaging;

import com.alibaba.fastjson2.JSON;
import com.youyu.framework.mq.core.SendRequest;
import com.youyu.framework.mq.core.YouYuMqTemplate;
import com.youyu.seckill.api.dto.SeckillStockRollbackMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import jakarta.annotation.Resource;

/**
 * 秒杀订单库存回滚消息生产者（基础设施层）
 * <p>
 * 职责：
 * 1. 发送秒杀订单库存回滚消息到 MQ（使用 YouYuMqTemplate，框架内置补偿表兜底）
 * 2. 由 seckill-service 消费并回滚 Redis 库存
 */
@Slf4j
@Component
public class SeckillStockRollbackMessageProducer {

    /**
     * 框架层提供的 MQ 模板
     * 事务内预写，提交后发送，失败由补偿任务重试
     */
    @Resource
    private YouYuMqTemplate youYuMqTemplate;
    /**
     * Topic：秒杀库存回滚主题
     */
    private static final String STOCK_ROLLBACK_TOPIC = "seckill-stock-rollback-topic";

    /**
     * Tag：消息标签
     */
    private static final String ROLLBACK_TAG = "rollback";

    /**
     * 发送秒杀订单库存回滚消息
     * <p>
     * 当秒杀订单超时未支付时，通知 seckill-service 回滚 Redis 中的库存和限购数量
     *
     * @param orderId    订单ID
     * @param userId     用户ID
     * @param productId  商品ID
     * @param quantity   购买数量
     * @param activityId 活动ID
     */
    public void sendSeckillStockRollbackMessage(Long orderId, Long userId, Long productId, 
                                                 Integer quantity, Long activityId) {
        SeckillStockRollbackMessage rollbackMessage = new SeckillStockRollbackMessage(
            orderId, userId, productId, quantity, activityId
        );

        String messageBody = JSON.toJSONString(rollbackMessage);
        youYuMqTemplate.sendStrict(SendRequest.of(STOCK_ROLLBACK_TOPIC, ROLLBACK_TAG, messageBody));

        log.info("秒杀库存回滚消息已预写，orderId: {}, activityId: {}", orderId, activityId);
    }
}

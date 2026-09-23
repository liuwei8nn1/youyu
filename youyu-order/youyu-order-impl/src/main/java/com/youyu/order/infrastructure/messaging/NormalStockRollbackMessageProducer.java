package com.youyu.order.infrastructure.messaging;

import com.alibaba.fastjson2.JSON;
import com.youyu.framework.mq.core.YouYuMqTemplate;
import com.youyu.order.api.dto.NormalStockRollbackMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 普通订单库存回滚消息生产者（基础设施层）
 * <p>
 * 职责：
 * 1. 发送普通订单库存回滚消息到 MQ（使用 YouYuMqTemplate，框架内置补偿表兜底）
 * 2. 由 product-service 消费并回滚数据库库存
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NormalStockRollbackMessageProducer {

    /**
     * 框架层提供的 MQ 模板
     * 自动处理消息发送失败时的补偿逻辑
     */
    private final YouYuMqTemplate youYuMqTemplate;

    /**
     * Topic：普通订单库存回滚主题
     */
    private static final String STOCK_ROLLBACK_TOPIC = "normal-stock-rollback-topic";

    /**
     * Tag：消息标签
     */
    private static final String ROLLBACK_TAG = "rollback";

    /**
     * 发送普通订单库存回滚消息
     * <p>
     * 当普通订单超时未支付时，通知 product-service 回滚数据库中的库存
     *
     * @param orderId   订单ID
     * @param productId 商品ID
     * @param quantity  购买数量
     */
    public void sendNormalStockRollbackMessage(Long orderId, Long productId, Integer quantity) {
        NormalStockRollbackMessage rollbackMessage = new NormalStockRollbackMessage(
            orderId, productId, quantity
        );

        String messageBody = JSON.toJSONString(rollbackMessage);
        youYuMqTemplate.send(STOCK_ROLLBACK_TOPIC, ROLLBACK_TAG, messageBody);

        log.info("普通订单库存回滚消息发送成功，orderId: {}, productId: {}, quantity: {}", 
            orderId, productId, quantity);
    }
}

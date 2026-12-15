package com.youyu.order.infrastructure.messaging;

import com.alibaba.fastjson2.JSON;
import com.youyu.framework.mq.core.SendRequest;
import com.youyu.framework.mq.core.YouYuMqTemplate;
import com.youyu.order.api.dto.NormalStockRollbackMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import jakarta.annotation.Resource;

/**
 * 商品库存回补消息生产者（基础设施层）
 * <p>
 * 职责：
 * 1. 发送商品库存回补消息到 MQ（使用 YouYuMqTemplate，框架内置补偿表兜底）
 * 2. 由 product-service 消费并回滚数据库库存
 * <p>
 * <b>普通订单与秒杀订单共用</b>：两条链路下单时都扣了 {@code yy_product.stock}，
 * 超时关单都要补回，消息体与订单类型无关（秒杀只是多一步 Redis 配额回补）。
 * 类名里的 Normal 是历史命名，别再据此判断只服务普通订单。
 */
@Slf4j
@Component
public class NormalStockRollbackMessageProducer {

    /**
     * 框架层提供的 MQ 模板
     * 事务内预写，提交后发送，失败由补偿任务重试
     */
    @Resource
    private YouYuMqTemplate youYuMqTemplate;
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
     * @param orderNo   订单号（商品侧库存流水按它归集）
     * @param productId 商品ID
     * @param quantity  购买数量
     */
    public void sendNormalStockRollbackMessage(Long orderId, String orderNo, Long productId, Integer quantity) {
        NormalStockRollbackMessage rollbackMessage = new NormalStockRollbackMessage(
            orderId, orderNo, productId, quantity
        );

        String messageBody = JSON.toJSONString(rollbackMessage);
        youYuMqTemplate.sendStrict(SendRequest.of(STOCK_ROLLBACK_TOPIC, ROLLBACK_TAG, messageBody));

        log.info("普通订单库存回滚消息已预写，orderId: {}, orderNo: {}, productId: {}, quantity: {}",
            orderId, orderNo, productId, quantity);
    }
}

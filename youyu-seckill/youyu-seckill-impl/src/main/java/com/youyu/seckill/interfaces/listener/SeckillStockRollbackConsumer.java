package com.youyu.seckill.interfaces.listener;

import com.alibaba.fastjson2.JSON;
import com.youyu.framework.mq.core.annotation.MqConsumer;
import com.youyu.framework.mq.core.annotation.MqHandler;
import com.youyu.seckill.api.dto.SeckillStockRollbackMessage;
import com.youyu.seckill.application.service.SeckillStockRollbackApplicationService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import jakarta.annotation.Resource;

/**
 * 秒杀库存回滚消息消费者（接口层）
 * <p>
 * 职责：
 * 1. 监听订单超时未支付消息
 * 2. 解析消息并委托给应用层处理
 * 3. 异常时由框架层自动触发 MQ 重试
 * <p>
 * 不加 {@code @Profile}：MQ 后端由 {@code youyu.mq.backend} 决定（dev=redis_stream、
 * 生产=rocketmq），消费者在两种后端下都能工作，与环境无关。
 * <p>
 * <b>不需要声明商户作用域</b>：回补 Redis 库存与限购记录只按 {@code productId} / {@code userId}
 * 定位，不碰受商户边界约束的仓储。将来回补逻辑真要读库时，fail closed 会直接把问题暴露出来，
 * 到那时再按语义补 {@code runAsMerchant} / {@code runWithoutTenantScope}。
 */
@Slf4j
@Component
@MqConsumer(group = "seckill-stock-rollback-consumer-group")
public class SeckillStockRollbackConsumer {

    @Resource
    private SeckillStockRollbackApplicationService stockRollbackService;

    @MqHandler(topic = "seckill-stock-rollback-topic", tag = "rollback")
    public void handle(String message) {
        log.info("收到秒杀库存回滚消息: {}", message);

        SeckillStockRollbackMessage rollbackMessage = JSON.parseObject(message, SeckillStockRollbackMessage.class);
        stockRollbackService.rollback(rollbackMessage);

        log.info("秒杀库存回滚成功，orderId: {}, productId: {}, userId: {}",
            rollbackMessage.getOrderId(),
            rollbackMessage.getProductId(),
            rollbackMessage.getUserId());
    }
}

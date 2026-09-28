package com.youyu.seckill.interfaces.listener;

import com.alibaba.fastjson2.JSON;
import com.youyu.framework.context.MerchantContextHolder;
import com.youyu.framework.mq.core.annotation.MqConsumer;
import com.youyu.framework.mq.core.annotation.MqHandler;
import com.youyu.seckill.api.dto.SeckillStockRollbackMessage;
import com.youyu.seckill.application.service.SeckillStockRollbackApplicationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * 秒杀库存回滚消息消费者（接口层）
 * <p>
 * 职责：
 * 1. 监听订单超时未支付消息
 * 2. 解析消息并委托给应用层处理
 * 3. 异常时由框架层自动触发 MQ 重试
 */
@Slf4j
@Component
@MqConsumer(group = "seckill-stock-rollback-consumer-group")
@Profile("!dev") // 关键：非 dev 环境才加载
@RequiredArgsConstructor
public class SeckillStockRollbackConsumer {

    private final SeckillStockRollbackApplicationService stockRollbackService;

    @MqHandler(topic = "seckill-stock-rollback-topic", tag = "rollback")
    public void handle(String message) {
        log.info("收到秒杀库存回滚消息: {}", message);

        // MQ 消费线程没有登录上下文（UserContextHolder 为 UserInfo.EMPTY）。
        // 秒杀库存回滚按 activityId / productId 定位，属系统级补偿操作，
        // 显式声明平台作用域以通过 MerchantScopedRepositoryImpl 的 fail closed 校验。
        MerchantContextHolder.runAsPlatform(() -> doHandle(message));
    }

    private void doHandle(String message) {
        SeckillStockRollbackMessage rollbackMessage = JSON.parseObject(message, SeckillStockRollbackMessage.class);
        stockRollbackService.rollback(rollbackMessage);

        log.info("秒杀库存回滚成功，orderId: {}, productId: {}, userId: {}",
            rollbackMessage.getOrderId(),
            rollbackMessage.getProductId(),
            rollbackMessage.getUserId());
    }
}

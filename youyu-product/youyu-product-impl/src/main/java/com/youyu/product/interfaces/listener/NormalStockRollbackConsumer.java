package com.youyu.product.interfaces.listener;

import com.alibaba.fastjson2.JSON;
import com.youyu.framework.context.MerchantContextHolder;
import com.youyu.framework.mq.core.annotation.MqConsumer;
import com.youyu.framework.mq.core.annotation.MqHandler;
import com.youyu.order.api.dto.NormalStockRollbackMessage;
import com.youyu.product.application.service.ProductApplicationService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import jakarta.annotation.Resource;

/**
 * 订单库存回补消费者（接口层）
 * <p>
 * 职责：
 * 1. 监听订单库存回补消息（普通订单、秒杀订单超时关单都会发）
 * 2. 调用领域服务回滚数据库库存
 * 3. 保证最终一致性
 */
@Slf4j
@Component
@MqConsumer(group = "normal-stock-rollback-consumer-group")
public class NormalStockRollbackConsumer {

    @Resource
    private ProductApplicationService productApplicationService;
    @MqHandler(topic = "normal-stock-rollback-topic", tag = "rollback")
    public void handle(String message) {
        log.info("收到订单库存回补消息，message: {}", message);

        // MQ 消费线程没有登录上下文（UserContextHolder 为 UserInfo.EMPTY）。
        // 库存回滚是按 productId 定位的系统级补偿操作，显式声明平台作用域
        // 以通过 MerchantScopedRepositoryImpl 的 fail closed 校验。
        MerchantContextHolder.runAsPlatform(() -> doHandle(message));
    }

    private void doHandle(String message) {
        // 1. 解析消息
        NormalStockRollbackMessage rollbackMessage = JSON.parseObject(message, NormalStockRollbackMessage.class);

        log.info("开始处理订单库存回补，orderId: {}, orderNo: {}, productId: {}, quantity: {}",
            rollbackMessage.getOrderId(),
            rollbackMessage.getOrderNo(),
            rollbackMessage.getProductId(),
            rollbackMessage.getQuantity());

        // 2. 经应用服务回滚库存（orderNo 落进流水，方便按订单对账）
        productApplicationService.rollbackStock(
            rollbackMessage.getProductId(), rollbackMessage.getQuantity(), rollbackMessage.getOrderNo());

        log.info("订单库存回补成功，orderId: {}, productId: {}, quantity: {}",
            rollbackMessage.getOrderId(),
            rollbackMessage.getProductId(),
            rollbackMessage.getQuantity());
    }
}

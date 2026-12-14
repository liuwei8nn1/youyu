package com.youyu.order.interfaces.listener;

import com.alibaba.fastjson2.JSON;
import com.youyu.framework.context.Env;
import com.youyu.framework.context.MerchantContextHolder;
import com.youyu.framework.mq.core.annotation.MqConsumer;
import com.youyu.framework.mq.core.annotation.MqHandler;
import com.youyu.order.api.dto.SeckillOrderMessage;
import com.youyu.order.application.service.OrderApplicationService;
import com.youyu.order.domain.command.SeckillOrderCreateCmd;
import com.youyu.order.infrastructure.external.converter.ShippingAddressConverter;
import com.youyu.order.infrastructure.metrics.OrderMetrics;
import java.util.Objects;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import jakarta.annotation.Resource;

/**
 * 秒杀订单消息消费者（接口层）
 * <p>
 * 职责：
 * 1. 监听秒杀订单消息
 * 2. 按消息里的商户号恢复商户作用域，再创建订单
 * 3. 消费异常由框架层自动触发重试 → 耗尽进死信
 * <p>
 * <b>为什么要按商户执行</b>：MQ 消费线程没有登录上下文（{@code UserInfo.EMPTY}），
 * 直接读仓储会被 fail closed 拒掉。用 {@code runAsMerchant} 而不是 {@code runWithoutTenantScope}，
 * 是因为消息里已经有可信的商户号（活动归属），按商户执行能让仓储继续追加
 * {@code merchant_id}，数据边界不会在异步链路里失效。
 * <p>
 * <b>为什么不捕获异常回滚库存</b>：消费抛异常说明「这一单还没建起来」，此时回滚 Redis 配额
 * 等于把别人已经抢到的名额还回去，用户拿着排队单号却永远等不到订单。而且异常里既有
 * 瞬时故障（商品服务抖动、扣库存超时——重试大概率成功），也有永久失败
 * （商品已删除——重试无意义），靠 {@code BusinessFaultException} 类型或 message
 * 都识别不干净（跨服务后 code 恒为 400，只能拼字符串）。所以统一<b>上抛给框架</b>：
 * 重试 {@code maxRetryAttempts} 次仍失败进死信，由运维用死信重放接口决定「重放」还是
 * 「手动回滚配额」。建单本身是幂等的（{@code findByIdIgnoreScope} 判重），重试/重放都安全。
 */
@Slf4j
@Component
@MqConsumer(group = "seckill-order-consumer-group", maxRetryAttempts = 2)
public class SeckillOrderConsumer {

    @Resource
    private OrderApplicationService orderApplicationService;
    /** 订单漏斗指标（建单成功计数） */
    @Resource
    private OrderMetrics orderMetrics;

    @MqHandler(topic = "seckill-order-topic", tag = "create-order")
    public void handle(String message) {
        // 仅开发环境启用 MQ 链路验证：带 "test" 字段的是测试消息，跳过业务逻辑直接 ACK
        if (Env.inDev() && message.contains("\"test\"")) {
            log.info("[MQ-TEST] 测试消息，跳过业务处理，直接 ACK payload={}", message);
            return;
        }

        SeckillOrderMessage seckillMessage = JSON.parseObject(message, SeckillOrderMessage.class);
        log.info("收到秒杀订单消息，orderId: {}, productId: {}",
                seckillMessage.getOrderId(), seckillMessage.getProductId());
        Objects.requireNonNull(seckillMessage.getShippingAddress(), "shippingAddress is required");
        // 消息契约：merchantId 由秒杀服务按活动归属生产时必填。缺失说明生产者有 bug，
        // runAsMerchant 会直接抛「merchantId 不能为空」→ 重试/死信，不做降级平台的推测性兜底
        MerchantContextHolder.runAsMerchant(seckillMessage.getMerchantId(), () -> doHandle(seckillMessage));
    }

    private void doHandle(SeckillOrderMessage seckillMessage) {
        // 创建订单：订单ID沿用秒杀服务扣减库存时生成的 ID（顾客手上的排队单号），
        // 这样「排队单号」与真实订单ID一致，且重复消费天然幂等。
        // 不捕获异常：任一步失败都上抛，让框架重试（瞬时故障能恢复），
        // 重试耗尽进死信后由人工决定重放或回滚配额
        SeckillOrderCreateCmd cmd = SeckillOrderCreateCmd.builder()
            .orderId(Long.valueOf(seckillMessage.getOrderId()))
            .userId(seckillMessage.getUserId())
            .productId(seckillMessage.getProductId())
            .quantity(seckillMessage.getQuantity())
            .amount(seckillMessage.getAmount())
            .activityId(seckillMessage.getActivityId())
            .shippingAddress(ShippingAddressConverter.INSTANCE.toDomain(seckillMessage.getShippingAddress()))
            .build();

        orderApplicationService.createSeckillOrder(cmd);

        // MQ 建单成功打点（订单漏斗第一环）
        orderMetrics.onOrderCreated();

        log.info("秒杀订单创建成功，orderId: {}", seckillMessage.getOrderId());
    }
}

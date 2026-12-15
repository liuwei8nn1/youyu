package com.youyu.seckill.application.service;

import java.math.BigDecimal;

import com.alibaba.csp.sentinel.Entry;
import com.alibaba.csp.sentinel.EntryType;
import com.alibaba.csp.sentinel.SphU;
import com.alibaba.csp.sentinel.slots.block.BlockException;
import com.youyu.common.i18n.I18N;
import com.youyu.order.api.dto.SeckillOrderMessage;
import com.youyu.seckill.application.converter.ShippingAddressConverter;
import com.youyu.seckill.application.dto.SeckillOrderRequest;
import com.youyu.seckill.domain.repository.UserRepository;
import com.youyu.common.model.Result;
import com.youyu.seckill.application.dto.SeckillOrderResponse;
import com.youyu.seckill.api.constant.SeckillI18nKey;
import com.youyu.seckill.domain.model.SeckillActivity;
import com.youyu.seckill.domain.service.SeckillStockDomainService;
import com.youyu.seckill.infrastructure.messaging.SeckillOrderMessageProducer;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import com.youyu.common.exception.BusinessFaultException;

/**
 * 秒杀订单应用服务（应用层）
 * <p>
 * 职责：
 * 1. 处理秒杀商品的下单流程
 * 2. 使用 Redis Lua 脚本原子扣减库存（同步）
 * 3. 提交时校验并固定地址，MQ 异步创建订单
 * 4. 适用于高并发秒杀场景，注重性能和快速响应
 */
@Slf4j
@Service
public class SeckillOrderApplicationService {

    /**
     * 活动级热点参数限流资源：按 activityId 维度统计，参数下标为 0。
     */
    private static final String SECKILL_ACTIVITY_RESOURCE = "seckill-activity";

    @Resource
    private SeckillStockDomainService stockDomainService;
    @Resource
    private SeckillOrderMessageProducer messageProducer;
    @Resource
    private UserRepository userRepository;

    /**
     * 秒杀商品下单（Redis + MQ 异步）
     * <p>
     * 核心流程：
     * 1. 用户级别限流检查（防止重复点击）
     * 2. 查询秒杀活动并校验
     * 3. 查询本人所选地址，固定地址快照与秒杀价格
     * 4. Redis Lua 脚本原子扣减库存（同步，快速失败）
     * 5. 记录用户购买数量
     * 6. 生成订单ID
     * 7. 发送 MQ 消息（异步创建订单）
     * 8. 立即返回排队结果
     * <p>
     * 优势：
     * - 高性能：Redis 扣减库存，QPS 可达数万
     * - 快速响应：用户无需等待订单创建完成
     * - 削峰填谷：MQ 异步处理，保护数据库
     * - 防重放：用户级别限流，避免重复请求
     * <p>
     * 注意：
     * - 最终一致性：订单可能延迟创建
     * - 需要补偿机制：处理 MQ 消费失败的情况
     *
     * @param userId     用户ID
     * @param request    商品、数量和选定的收货地址
     * @return 秒杀订单响应（包含订单ID和状态）
     */
    public Result<SeckillOrderResponse> createSeckillOrder(Long userId, SeckillOrderRequest request) {
        Long productId = request.getProductId();
        Integer quantity = request.getQuantity();
        log.info("秒杀订单创建开始，userId: {}, productId: {}, quantity: {}", userId, productId, quantity);

        // 1. 用户级别限流
        if (!stockDomainService.checkUserFrequencyLimit(userId, productId)) {
            return Result.error(I18N.msg(SeckillI18nKey.SECKILL_FREQUENCY_LIMIT));
        }

        // 2. 获取活动并校验时间
        SeckillActivity activity = stockDomainService.getCachedActivity(productId);
        activity.assertActive();

        // 活动级热点参数限流：按 activityId 统计，阈值由 Nacos param-flow 规则下发
        try (Entry entry = SphU.entry(SECKILL_ACTIVITY_RESOURCE, EntryType.IN, 1, activity.getId())) {

            // 3. 获取秒杀价格（聚合根自校验）
            BigDecimal seckillPrice = activity.getValidatedSeckillPrice();
            // 订单金额是「秒杀价 × 数量」：MQ 消息里的 amount 直接被订单服务当作订单金额使用，
            // 只传单价会让 quantity > 1 的秒杀订单少收钱
            BigDecimal amount = seckillPrice.multiply(BigDecimal.valueOf(quantity));

            var address = userRepository.findAddress(userId, request.getAddressId())
                    .orElseThrow(() -> BusinessFaultException.of(SeckillI18nKey.SECKILL_ADDRESS_NOT_FOUND));
            var shippingAddress = ShippingAddressConverter.INSTANCE.toSnapshot(address);

            // 4. 原子扣减库存（库存/限购 Key 的 TTL 取「活动结束 + 24h」，避免跨天活动限购重置）
            stockDomainService.deductStockAndRecordPurchase(
                    productId, userId, quantity, activity.getLimitPerUser(), activity.getKeyTtlSeconds());

            // 5. 生成订单ID + 发送 MQ
            String orderId = messageProducer.generateOrderId();
            try {
                messageProducer.send(new SeckillOrderMessage(orderId, userId, activity.getMerchantId(),
                        productId, quantity, amount, activity.getId(), shippingAddress));
                log.info("秒杀订单消息发送成功，orderId: {}", orderId);
                return Result.success(SeckillOrderResponse.of(orderId, I18N.msg(SeckillI18nKey.SECKILL_QUEUED)));
            } catch (Exception e) {
                log.error("秒杀订单消息发送失败，回滚库存，orderId: {}", orderId, e);
                try {
                    stockDomainService.rollbackStockAndPurchase(productId, userId, quantity);
                } catch (Exception rollbackEx) {
                    // 发送失败 + 回滚失败 = 库存/限购已扣但订单不会创建，属于库存不一致，必须 error 并可单独告警
                    log.error("秒杀订单消息发送失败且库存回滚失败，productId: {}, userId: {}, quantity: {}, orderId: {}",
                            productId, userId, quantity, orderId, rollbackEx);
                    rollbackEx.addSuppressed(e);
                    throw new IllegalStateException("秒杀订单消息发送失败且库存回滚失败: orderId=" + orderId, rollbackEx);
                }
                // 发送失败但回滚成功：对外是服务端故障（5xx），不是「业务规则不满足」，别用 200 掩盖
                throw new IllegalStateException("秒杀订单消息发送失败: orderId=" + orderId, e);
            }
        } catch (BlockException e) {
            log.warn("秒杀活动热点参数限流触发，activityId: {}, userId: {}", activity.getId(), userId);
            // 「抢不到」是业务结果：HTTP 200 + 通用业务码。限流次数看
            // youyu_sentinel_block_total{resource="...", type="param_flow"}，不靠 HTTP 429
            return Result.error(I18N.msg(SeckillI18nKey.SECKILL_SYSTEM_BUSY));
        }
    }
}

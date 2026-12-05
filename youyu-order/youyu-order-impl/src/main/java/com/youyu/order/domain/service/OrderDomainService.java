package com.youyu.order.domain.service;

import com.youyu.order.domain.command.SeckillOrderCreateCmd;
import com.youyu.order.domain.model.Order;
import com.youyu.order.domain.model.ShippingAddress;
import com.youyu.common.util.CheckDigitUtil;
import com.youyu.common.model.SnowflakeIdGenerator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import jakarta.annotation.Resource;

/**
 * 订单领域服务（领域层）
 * <p>
 * 职责：
 * 1. 封装订单相关的业务逻辑
 * 2. 生成订单ID和订单号
 * 3. 验证订单数据的有效性
 */
@Slf4j
@Service
public class OrderDomainService {

    @Resource
    private SnowflakeIdGenerator snowflakeIdGenerator;
    /**
     * 创建普通订单
     *
     * @param userId           用户ID
     * @param productId        商品ID
     * @param productName      商品名称（下单时快照，商品改名后历史订单仍可还原）
     * @param merchantId       所属商户ID（从商品继承）
     * @param quantity         购买数量
     * @param price            商品单价
     * @param shippingAddress  收货地址快照
     * @return 订单聚合根
     */
    public Order createNormalOrder(Long userId, Long productId, String productName, Long merchantId,
                                                                Integer quantity, BigDecimal price,
                                                                ShippingAddress shippingAddress) {
        log.info("创建普通订单，userId: {}, productId: {}, merchantId: {}, quantity: {}",
                userId, productId, merchantId, quantity);

        Long orderId = snowflakeIdGenerator.nextId();
        String orderNo = CheckDigitUtil.addCheckDigit(orderId);
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime payExpireTime = now.plusMinutes(Order.NORMAL_ORDER_PAY_TIMEOUT_MINUTES);

        Order order = Order.createNormalOrder(userId, productId, productName, merchantId, quantity, price, shippingAddress);
        order.initialize(orderId, orderNo, payExpireTime);
        order.validate();

        log.info("普通订单创建成功，orderId: {}, orderNo: {}, amount: {}",
                orderId, orderNo, order.getAmount());
        return order;
    }

    /**
     * 创建秒杀订单
     *
     * @param cmd 秒杀建单命令（含商家归属与收货地址快照）
     * @return 订单聚合根
     */
    public Order createSeckillOrder(SeckillOrderCreateCmd cmd) {
        log.info("创建秒杀订单，orderId: {}, userId: {}, productId: {}, merchantId: {}, activityId: {}",
                cmd.orderId(), cmd.userId(), cmd.productId(), cmd.merchantId(), cmd.activityId());

        // 订单ID必须沿用秒杀服务生成的「排队单号」：它是命令的必填项（构造器已校验），
        // 这里再生成一个雪花ID会让顾客手里的号查不到订单
        String orderNo = CheckDigitUtil.addCheckDigit(cmd.orderId());
        LocalDateTime payExpireTime = LocalDateTime.now()
                .plusMinutes(Order.SECKILL_ORDER_PAY_TIMEOUT_MINUTES);

        Order order = Order.createSeckillOrder(cmd);
        order.initialize(cmd.orderId(), orderNo, payExpireTime);
        order.validate();

        log.info("秒杀订单创建成功，orderId: {}, orderNo: {}", cmd.orderId(), orderNo);
        return order;
    }

    /**
     * 处理订单超时（领域层）
     * <p>
     * 职责：
     * 1. 验证订单状态
     * 2. 标记订单为超时状态
     *
     * @param order 订单聚合根
     */
    public void handleOrderTimeout(Order order) {
        log.info("处理订单超时，orderId: {}, orderType: {}", order.getId(), order.getOrderType());
        
        // 检查订单是否已支付
        if (order.isPaid()) {
            log.warn("订单已支付，无需处理超时，orderId: {}", order.getId());
            return;
        }
        
        // 标记订单为超时状态
        order.markAsTimeout();
        
        log.info("订单超时处理完成，orderId: {}", order.getId());
    }

    /**
     * 生成订单ID
     *
     * @return 订单ID
     */
    public String generateOrderId() {
        return String.valueOf(snowflakeIdGenerator.nextId());
    }
}
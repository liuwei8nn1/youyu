package com.youyu.order.api.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 订单超时未支付消息（通用，支持普通订单和秒杀订单）
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SeckillOrderTimeoutMessage implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 订单ID */
    private Long orderId;

    /** 用户ID */
    private Long userId;

    /**
     * 所属商户ID
     * <p>
     * <b>生产时必填</b>：消费端据此用 {@code runAsMerchant} 恢复商户作用域，让仓储继续追加
     * {@code merchant_id}。缺失即契约被破坏，消费端直接失败，不降级平台
     * （降级等于在消费过程中放弃数据边界）。
     */
    private Long merchantId;

    /** 商品ID */
    private Long productId;

    /** 购买数量 */
    private Integer quantity;

    /** 订单类型：NORMAL-普通订单，SECKILL-秒杀订单 */
    private String orderType;

    /** 活动ID（仅秒杀订单有值） */
    private Long activityId;
}
package com.youyu.order.api.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.math.BigDecimal;

/**
 * 秒杀订单 MQ 消息
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SeckillOrderMessage implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 订单ID
     * <p>
     * 由秒杀服务在扣减库存时生成，也是返回给顾客的「排队单号」。
     * 订单服务直接用它当订单主键：顾客用排队单号即可查单，重复消费同一条消息天然幂等。
     */
    private String orderId;

    /** 用户ID */
    private Long userId;

    /**
     * 所属商户ID（活动归属）
     * <p>
     * <b>生产时必填</b>：消费端据此用 {@code runAsMerchant} 恢复商户作用域，仓储才会继续追加
     * {@code merchant_id}。缺失即契约被破坏，消费端直接失败（不降级平台——那等于放弃数据边界）。
     */
    private Long merchantId;

    /** 商品ID */
    private Long productId;

    /** 购买数量 */
    private Integer quantity;

    /** 订单金额 */
    private BigDecimal amount;

    /** 秒杀活动ID */
    private Long activityId;

    /** 接受抢购时固定的收货地址，必填；消费时不再查询用户默认地址。 */
    private ShippingAddressDTO shippingAddress;
}

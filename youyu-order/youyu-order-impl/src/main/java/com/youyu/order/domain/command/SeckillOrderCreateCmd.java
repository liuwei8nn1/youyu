package com.youyu.order.domain.command;

import java.math.BigDecimal;

import com.youyu.order.domain.model.ShippingAddress;
import lombok.Builder;

/**
 * 秒杀订单创建参数。
 * <p>
 * 应用层补齐 {@code merchantId} 与收货地址后交给领域服务，构造订单本身不再依赖外部查询。
 */
@Builder(toBuilder = true)
public record SeckillOrderCreateCmd(Long userId,
                                    Long productId,
                                    Long merchantId,
                                    Integer quantity,
                                    BigDecimal amount,
                                    Long activityId,
                                    ShippingAddress shippingAddress) {
}

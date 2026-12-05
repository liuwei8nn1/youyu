package com.youyu.order.domain.command;

import java.math.BigDecimal;
import java.util.Objects;

import com.youyu.order.domain.model.ShippingAddress;
import lombok.Builder;

/**
 * 秒杀订单创建参数。
 * <p>
 * 应用层补齐 {@code merchantId} 与收货地址后交给领域服务，构造订单本身不再依赖外部查询。
 * <p>
 * {@code orderId} 由秒杀服务在扣减库存时生成（也是返回给顾客的「排队单号」），
 * 订单服务直接拿它当订单主键：顾客用排队单号就能查到订单，重复消费同一条消息也不会建出第二单。
 * <b>它是必填的</b>——「排队单号」与订单ID必须是同一个值，订单服务自己另生成一个
 * 就等于顾客手上的号查不到订单；缺失只可能是生产者或消息体有 bug，直接失败。
 * <p>
 * 必填校验放在 record 的构造器里：{@code builder()} 也走这里，所以校验发生在出口，
 * 领域服务与建单代码里不必再写一遍判空。
 * <p>
 * {@code merchantId} / {@code productName} / {@code productPrice} / {@code shippingAddress}
 * 是应用层回源后补齐的，构造时还不存在，故不在此校验。
 */
@Builder(toBuilder = true)
public record SeckillOrderCreateCmd(Long orderId,
                                    Long userId,
                                    Long productId,
                                    String productName,
                                    BigDecimal productPrice,
                                    Long merchantId,
                                    Integer quantity,
                                    BigDecimal amount,
                                    Long activityId,
                                    ShippingAddress shippingAddress) {

    public SeckillOrderCreateCmd {
        Objects.requireNonNull(orderId, "秒杀订单ID(orderId)不能为空：它由秒杀服务生成，同时是顾客手上的排队单号");
        Objects.requireNonNull(userId, "秒杀订单的 userId 不能为空");
        Objects.requireNonNull(productId, "秒杀订单的 productId 不能为空");
        Objects.requireNonNull(quantity, "秒杀订单的 quantity 不能为空");
        Objects.requireNonNull(amount, "秒杀订单的 amount 不能为空");
    }
}

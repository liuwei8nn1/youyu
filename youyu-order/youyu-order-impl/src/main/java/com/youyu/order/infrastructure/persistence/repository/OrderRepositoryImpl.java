package com.youyu.order.infrastructure.persistence.repository;

import com.youyu.framework.datasource.mybatis.MerchantScopedRepositoryImpl;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import com.youyu.order.domain.model.Order;
import com.youyu.order.domain.repository.OrderRepository;
import com.youyu.order.infrastructure.persistence.converter.OrderConverter;
import com.youyu.order.infrastructure.persistence.entity.OrderDO;
import com.youyu.order.infrastructure.persistence.mapper.OrderMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * 订单仓储实现
 * <p>继承 {@link MerchantScopedRepositoryImpl}，商户员工只能处理本商户的订单
 */
@Slf4j
@Repository
public class OrderRepositoryImpl extends MerchantScopedRepositoryImpl<OrderDO, OrderMapper, Long>
        implements OrderRepository {

    @Override
    public void save(Order order) {
        OrderDO orderDO = OrderConverter.INSTANCE.toDO(order);
        if (orderDO.getId() == null) {
            super.save(orderDO);
            order.setId(orderDO.getId());
            log.info("订单保存成功，orderId: {}, merchantId: {}", orderDO.getId(), orderDO.getMerchantId());
        } else {
            super.update(orderDO);
            log.info("订单更新成功，orderId: {}", orderDO.getId());
        }
    }

    @Override
    public void update(Order order) {
        OrderDO orderDO = OrderConverter.INSTANCE.toDO(order);
        super.update(orderDO);
        log.info("订单更新成功，orderId: {}", orderDO.getId());
    }

    @Override
    public Optional<Order> findById(Long orderId) {
        return Optional.ofNullable(OrderConverter.INSTANCE.toAggregate(super.get(orderId)));
    }

    @Override
    public Optional<Order> findByOrderNo(String orderNo) {
        SmartQueryWrapper<OrderDO> wrapper = new SmartQueryWrapper<OrderDO>().eq(OrderDO.ORDER_NO, orderNo);
        return Optional.ofNullable(OrderConverter.INSTANCE.toAggregate(selectOne(wrapper)));
    }
}

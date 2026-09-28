package com.youyu.order.domain.repository;

import java.util.Optional;

import com.youyu.order.domain.model.Order;

public interface OrderRepository {

    void save(Order order);

    void update(Order order);

    Optional<Order> findById(Long orderId);

    Optional<Order> findByOrderNo(String orderNo);
}
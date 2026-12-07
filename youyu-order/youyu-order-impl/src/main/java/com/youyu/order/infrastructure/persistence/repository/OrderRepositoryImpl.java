package com.youyu.order.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.youyu.framework.datasource.mybatis.BaseDO;
import com.youyu.framework.datasource.mybatis.MerchantScopedRepositoryImpl;
import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import com.youyu.order.domain.model.Order;
import com.youyu.order.domain.query.OrderQuery;
import com.youyu.order.domain.repository.OrderRepository;
import com.youyu.order.infrastructure.persistence.converter.OrderConverter;
import com.youyu.order.infrastructure.persistence.entity.OrderDO;
import com.youyu.order.infrastructure.persistence.mapper.OrderMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Repository;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 订单仓储实现
 * <p>继承 {@link MerchantScopedRepositoryImpl}，商户员工只能处理本商户的订单
 */
@Slf4j
@Repository
public class OrderRepositoryImpl extends MerchantScopedRepositoryImpl<OrderDO, OrderMapper, Long>
        implements OrderRepository {

    /**
     * 保存新订单（仅插入）
     * <p>
     * <b>不能用「id 是否为空」判断插入还是更新</b>：订单 ID 在建单时就由雪花算法生成
     * （{@code Order.initialize} 已赋值），拿 id 判空会把所有新订单都走成 UPDATE，
     * 影响行数为 0 且没有任何报错 —— 订单「创建成功」了但库里没有。
     * 更新请走 {@link #update(Order)}。
     */
    @Override
    public void save(Order order) {
        OrderDO orderDO = OrderConverter.INSTANCE.toDO(order);
        super.save(orderDO);
        order.setId(orderDO.getId());
        log.info("订单保存成功，orderId: {}, merchantId: {}, orderType: {}",
                orderDO.getId(), orderDO.getMerchantId(), orderDO.getOrderType());
    }

    @Override
    public void update(Order order) {
        OrderDO orderDO = OrderConverter.INSTANCE.toDO(order);
        super.update(orderDO);
        log.info("订单更新成功，orderId: {}", orderDO.getId());
    }

    /**
     * 条件支付：走 baseDao，不追加商户边界
     * <p>
     * 顾客没有商户归属，带边界会 fail closed；订单归属已由应用层按 {@code userId} 判定，
     * 因此这里只按主键 + 状态做条件更新。
     */
    @Override
    public boolean markPaidIfPending(Long orderId, String payChannel, String payNo, LocalDateTime payTime) {
        OrderDO patch = new OrderDO();
        patch.setStatus(Order.STATUS_PAID);
        patch.setPayChannel(payChannel);
        patch.setPayNo(payNo);
        patch.setPayTime(payTime);
        UpdateWrapper<OrderDO> wrapper = new UpdateWrapper<OrderDO>()
                .eq(BaseDO.ID, orderId)
                .eq(OrderDO.STATUS, Order.STATUS_PENDING);
        return baseDao.update(patch, wrapper) > 0;
    }

    /**
     * 条件超时：同样走 baseDao，只按主键 + 状态更新，避免与支付并发时互相覆盖
     */
    @Override
    public boolean markTimeoutIfPending(Long orderId) {
        OrderDO patch = new OrderDO();
        patch.setStatus(Order.STATUS_CANCELLED);
        UpdateWrapper<OrderDO> wrapper = new UpdateWrapper<OrderDO>()
                .eq(BaseDO.ID, orderId)
                .eq(OrderDO.STATUS, Order.STATUS_PENDING);
        return baseDao.update(patch, wrapper) > 0;
    }

    @Override
    public Optional<Order> findById(Long orderId) {
        return Optional.ofNullable(OrderConverter.INSTANCE.toAggregate(super.get(orderId)));
    }

    @Override
    public Optional<Order> findByIdIgnoreScope(Long orderId) {
        // 直接走 baseDao.selectById（逻辑删除仍由 MP 处理），不经过 scope()：
        // 幂等判定必须「真存在就认」，否则脏 merchantId 的消息会让已落库的订单被误判为不存在
        return Optional.ofNullable(baseDao.selectById(orderId))
                .map(OrderConverter.INSTANCE::toAggregate);
    }

    @Override
    public Optional<Order> findByOrderNo(String orderNo) {
        SmartQueryWrapper<OrderDO> wrapper = new SmartQueryWrapper<OrderDO>().eq(OrderDO.ORDER_NO, orderNo);
        return Optional.ofNullable(OrderConverter.INSTANCE.toAggregate(selectOne(wrapper)));
    }

    @Override
    public Optional<Order> findByOrderNoIgnoreScope(String orderNo) {
        // 同 findByIdIgnoreScope：不经过 scope()，供顾客查自己的订单用（归属由应用层按 userId 判）
        SmartQueryWrapper<OrderDO> wrapper = new SmartQueryWrapper<OrderDO>().eq(OrderDO.ORDER_NO, orderNo);
        return Optional.ofNullable(OrderConverter.INSTANCE.toAggregate(baseDao.selectOne(wrapper)));
    }

    @Override
    public Page<Order> listPage(Page<?> page, OrderQuery query) {
        SmartQueryWrapper<OrderDO> wrapper = new SmartQueryWrapper<OrderDO>();
        if (StringUtils.hasText(query.orderNo())) {
            wrapper.eq(OrderDO.ORDER_NO, query.orderNo().trim());
        }
        if (query.status() != null) {
            wrapper.eq(OrderDO.STATUS, query.status());
        }
        if (StringUtils.hasText(query.orderType())) {
            wrapper.eq(OrderDO.ORDER_TYPE, query.orderType().trim());
        }
        if (query.startTime() != null) {
            wrapper.ge(OrderDO.CREATE_TIME, query.startTime());
        }
        if (query.endTime() != null) {
            wrapper.le(OrderDO.CREATE_TIME, query.endTime());
        }
        // 平台侧按商户筛选；商户身份的强制条件由基类追加，两者互不替代
        if (query.merchantId() != null) {
            wrapper.eq(OrderDO.MERCHANT_ID, query.merchantId());
        }
        // 订单列表按创建时间倒序：最新订单（含刚被 MQ 创建出来的秒杀订单）永远在第一页
        wrapper.orderByDesc(OrderDO.CREATE_TIME);

        Page<OrderDO> orderDOPage = selectPage(page, wrapper);
        return orderDOPage.transform(OrderConverter.INSTANCE::toAggregate);
    }

    @Override
    public long countUnfinishedByProduct(Long productId) {
        SmartQueryWrapper<OrderDO> wrapper = new SmartQueryWrapper<OrderDO>()
                .eq(OrderDO.PRODUCT_ID, productId)
                // 0-待支付 1-已支付 2-已发货：都还没走完，商品不能被删
                .in(OrderDO.STATUS, List.of(Order.STATUS_PENDING, Order.STATUS_PAID, Order.STATUS_SHIPPED));
        Long count = count(wrapper);
        return count == null ? 0L : count;
    }
}

package com.youyu.order.domain.repository;

import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.order.domain.model.Order;
import com.youyu.order.domain.query.OrderQuery;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface OrderRepository {

    void save(Order order);

    void update(Order order);

    /**
     * 条件支付：仅当订单仍为「待支付」时更新为已支付
     * <p>
     * 与超时关单并发时，谁先更新成功谁生效。返回 {@code false} 表示订单已不是待支付状态，
     * 调用方不得再写支付字段。
     *
     * @return 是否更新成功（影响 1 行）
     */
    boolean markPaidIfPending(Long orderId, String payChannel, String payNo, LocalDateTime payTime);

    /**
     * 条件超时：仅当订单仍为「待支付」时更新为已取消
     * <p>
     * 支付成功后的超时消息必须影响 0 行，从而跳过库存回补。
     *
     * @return 是否更新成功（影响 1 行）
     */
    boolean markTimeoutIfPending(Long orderId);

    Optional<Order> findById(Long orderId);

    /**
     * 按主键查订单，**故意不加商户边界**
     * <p>
     * 只给「幂等判定」用：MQ 重复消费时判断订单是否已落库。若带商户条件，
     * 一条 `merchantId` 与订单不一致的脏消息会查不到已存在的订单，进而走「回滚库存」分支——
     * 订单在、货退回，直接超卖。只读、按主键，不对外暴露查询能力。
     *
     * @param orderId 订单ID
     * @return 订单（存在即返回，不判断可见性）
     */
    Optional<Order> findByIdIgnoreScope(Long orderId);

    Optional<Order> findByOrderNo(String orderNo);

    /**
     * 按订单号查订单，<b>故意不加商户边界</b>
     * <p>
     * 给顾客查自己的订单用：顾客没有商户归属，带边界只会 fail closed；
     * 授权由应用层按 {@code userId} 判定，仓储不承担可见性判断。
     *
     * @param orderNo 订单号
     * @return 订单（存在即返回，不判断可见性）
     */
    Optional<Order> findByOrderNoIgnoreScope(String orderNo);

    /**
     * 分页查询订单（管理端列表）
     *
     * @param page  分页参数
     * @param query 查询条件
     * @return 订单分页结果（商户边界由实现类按登录身份追加）
     */
    Page<Order> listPage(Page<?> page, OrderQuery query);

    /**
     * 统计某商品下「未完成」的订单数（待支付 / 已支付 / 已发货）
     * <p>
     * 供商品服务在删除商品前校验：还有未完成订单时不删，避免支付/发货找不到商品。
     * 这是系统级查询，调用方需声明平台作用域（内部接口已处理）。
     *
     * @param productId 商品ID
     * @return 未完成订单数
     */
    long countUnfinishedByProduct(Long productId);

    /**
     * 查询某用户最近的订单（面向 AI 上下文注入：只给摘要、不暴露地址）。
     *
     * @param userId 用户ID（调用方保证来自登录态）
     * @param limit  最多返回条数
     * @return 订单列表（按创建时间倒序）
     */
    List<Order> listByUser(Long userId, int limit);
}

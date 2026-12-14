package com.youyu.product.domain.repository;

import java.util.Optional;

import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.product.domain.model.Product;
import com.youyu.product.domain.query.ProductQuery;

public interface ProductRepository {

    void save(Product product);

    Optional<Product> findById(Long productId);

    /**
     * 更新商品展示信息（名称 / 描述 / 价格）
     * <p>
     * <b>只写这三列</b>：{@code stock} 由扣减/回补的原子 SQL 维护，整行回写会把并发下单
     * 刚扣掉的库存恢复成读取时的旧值（少卖）。版本号只拦「两个人同时编辑同一商品」。
     *
     * @param product         商品（主键必填）
     * @param expectedVersion 期望版本号；为空时用 {@code product.version}（本次请求内读到的值）
     * @throws com.youyu.common.exception.BusinessFaultException 版本不匹配
     */
    void updateInfo(Product product, Integer expectedVersion);

    /**
     * 按「当前状态」条件更新商品状态（上下架 / 逻辑删除）
     * <p>
     * 用 {@code WHERE status = 读到的状态} 而不是版本号：状态机并发下，0 行说明别人刚改过状态，
     * 直接判冲突比「版本对不上」更贴近语义。
     *
     * @param productId  商品ID
     * @param fromStatus 期望的当前状态
     * @param toStatus   目标状态
     * @return 是否更新成功（false 表示状态已被他人改变）
     */
    boolean changeStatus(Long productId, Integer fromStatus, Integer toStatus);

    /**
     * 分页查询商品（按商品ID倒序，商户边界由实现类控制）
     *
     * @param page  分页参数
     * @param query 查询条件
     * @return 商品分页结果
     */
    Page<Product> listPage(Page<?> page, ProductQuery query);

    /**
     * 分页查询上架商品（C 端公开数据，越过商户边界）
     * <p>
     * 顾客没有商户归属，走带边界的查询会 fail closed；上架商品本身就是跨商户的公开数据，
     * 因此直接查库，不追加 {@code merchant_id} 条件。
     *
     * @param page    分页参数
     * @param keyword 商品名称关键词（模糊，可为空）
     * @return 上架商品分页结果
     */
    Page<Product> listPublicPage(Page<?> page, String keyword);

    /**
     * 按主键查询上架商品（C 端公开数据，越过商户边界）
     *
     * @param productId 商品ID
     * @return 上架商品；不存在或已下架时为空
     */
    Optional<Product> findPublicById(Long productId);

    boolean deductStock(Long productId, Integer quantity);

    /**
     * 回滚库存（订单超时未支付时调用）
     *
     * @param productId 商品ID
     * @param quantity  回滚数量
     */
    void rollbackStock(Long productId, Integer quantity);
}
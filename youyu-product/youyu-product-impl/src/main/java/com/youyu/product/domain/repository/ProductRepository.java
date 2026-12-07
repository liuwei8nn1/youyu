package com.youyu.product.domain.repository;

import java.util.Optional;

import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.product.domain.model.Product;
import com.youyu.product.domain.query.ProductQuery;

public interface ProductRepository {

    void save(Product product);

    Optional<Product> findById(Long productId);

    void update(Product product);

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
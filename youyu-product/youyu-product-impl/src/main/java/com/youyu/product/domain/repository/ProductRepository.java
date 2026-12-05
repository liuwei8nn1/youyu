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

    boolean deductStock(Long productId, Integer quantity);

    /**
     * 回滚库存（订单超时未支付时调用）
     *
     * @param productId 商品ID
     * @param quantity  回滚数量
     */
    void rollbackStock(Long productId, Integer quantity);
}
package com.youyu.seckill.domain.repository;

import com.youyu.product.api.dto.ProductDetailDTO;

import java.util.Optional;

/**
 * 商品仓储端口（领域层）
 * <p>
 * 秒杀活动归属商品的商户，创建/更新活动时必须回源确认商品存在且归属正确，
 * 因此领域层只声明「按 ID 取商品」这一个端口，具体调用由基础设施层 adapter 实现。
 */
public interface ProductRepository {

    /**
     * 根据商品ID查询商品详情
     *
     * @param productId 商品ID
     * @return 商品详情；不存在或调用失败时为空
     */
    Optional<ProductDetailDTO> findById(Long productId);
}

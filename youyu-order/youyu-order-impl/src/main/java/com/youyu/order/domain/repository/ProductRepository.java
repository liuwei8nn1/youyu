package com.youyu.order.domain.repository;

import com.youyu.product.api.dto.ProductDetailDTO;
import java.util.Optional;

/**
 * 商品仓储接口(领域层)
 * <p>
 * 职责:
 * 1. 抽象商品相关的外部查询
 * 2. 领域层不关心具体实现(HTTP/RPC/MQ)
 * 3. 返回 DTO 或领域对象
 * <p>
 * DDD 设计说明:
 * - 这是领域层的端口(Port),定义契约
 * - 具体实现在基础设施层(Adapter)
 * - 符合依赖倒置原则(DIP)
 * <p>
 * 注意:
 * - 这里返回 ProductDetailDTO 是因为商品信息来自外部服务
 * - 如果商品属于本领域,应该返回 ProductAggregate
 */
public interface ProductRepository {
    
    /**
     * 根据商品ID查询商品详情
     *
     * @param productId 商品ID
     * @return 商品详情
     */
    Optional<ProductDetailDTO> findById(Long productId);

    /**
     * 查询商品详情，失败时原样抛出商品服务的失败（状态码 / 业务码 / 已渲染文案）。
     * <p>
     * 供「不翻译下游文案、直接把下游异常暴露给调用方」的场景使用，
     * 与 {@link #findById(Long)}（仅下游明确返回资源不存在时为空）的区别是失败一律抛出。
     *
     * @param productId 商品ID
     * @return 商品详情（可能为 null）
     */
    ProductDetailDTO requireProductDetail(Long productId);

    /**
     * 扣减商品库存（下单用）
     * <p>
     * 由商品服务在数据库侧扣减，靠 {@code stock >= quantity} 保证不会扣成负数；
     * 库存不足会抛业务异常，不允许静默失败。
     *
     * @param productId 商品ID
     * @param quantity  扣减数量
     * @param orderNo   订单号（商品侧库存流水按它归集）
     */
    void deductStock(Long productId, Integer quantity, String orderNo);

    /**
     * 回滚商品库存（下单落库失败、订单超时取消时回补）
     *
     * @param productId 商品ID
     * @param quantity  回补数量
     * @param orderNo   订单号（与扣减流水对应）
     */
    void rollbackStock(Long productId, Integer quantity, String orderNo);
}

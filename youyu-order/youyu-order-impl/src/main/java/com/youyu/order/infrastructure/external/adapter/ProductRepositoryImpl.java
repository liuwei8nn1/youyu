package com.youyu.order.infrastructure.external.adapter;

import com.youyu.common.exception.GenericErrorCode;
import com.youyu.common.model.Result;
import com.youyu.order.api.constant.OrderI18nKey;
import com.youyu.order.domain.repository.ProductRepository;
import com.youyu.product.api.client.ProductFeignClient;
import com.youyu.product.api.dto.ProductDetailDTO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import jakarta.annotation.Resource;
import com.youyu.common.exception.BusinessFaultException;

/**
 * 商品仓储实现(基础设施层 - Adapter)
 * <p>
 * 职责:
 * 1. 实现领域层定义的 ProductRepository 接口
 * 2. 封装对 ProductFeignClient 的调用，隔离外部 DTO
 * <p>
 * 只把「商品不存在」翻译成空 Optional；调用失败（商品服务宕机 / 超时）如实抛出——
 * 吞掉异常返回空会让上层报「商品不存在」，把基础设施故障伪装成业务错误。
 * <p>
 * DDD 设计说明:
 * - 这是基础设施层的适配器(Adapter)
 * - 将外部服务(Feign)适配为领域层需要的接口
 * - 符合六边形架构(Hexagonal Architecture)
 */
@Slf4j
@Repository
public class ProductRepositoryImpl implements ProductRepository {

    @Resource
    private ProductFeignClient productFeignClient;

    @Override
    public Optional<ProductDetailDTO> findById(Long productId) {
        log.info("查询商品详情，productId: {}", productId);

        Result<ProductDetailDTO> result = productFeignClient.getProductDetail(productId);

        if (result == null || !result.isSuccess() || result.getData() == null) {
            log.warn("未找到商品信息，productId: {}", productId);
            return Optional.empty();
        }

        ProductDetailDTO product = result.getData();
        log.info("查询商品详情成功，productId: {}, productName: {}", productId, product.getProductName());
        return Optional.of(product);
    }

    @Override
    public void deductStock(Long productId, Integer quantity, String orderNo) {
        log.info("扣减商品库存，productId: {}, quantity: {}, orderNo: {}", productId, quantity, orderNo);

        Result<Boolean> result = productFeignClient.deductStock(productId, quantity, orderNo);
        if (result == null || !result.isSuccess() || !Boolean.TRUE.equals(result.getData())) {
            // 商品服务侧库存不足会直接抛业务异常；这里兜住「返回 false / 响应异常」的情况，
            // 不让订单带着未扣减的库存落库
            log.warn("扣减商品库存失败，productId: {}, quantity: {}", productId, quantity);
            throw BusinessFaultException.withKey(GenericErrorCode.STOCK_INSUFFICIENT, OrderI18nKey.ORDER_STOCK_INSUFFICIENT);
        }
    }

    @Override
    public void rollbackStock(Long productId, Integer quantity, String orderNo) {
        log.info("回滚商品库存，productId: {}, quantity: {}, orderNo: {}", productId, quantity, orderNo);
        Result<Void> result = productFeignClient.rollbackStock(productId, quantity, orderNo);
        if (result == null || !result.isSuccess()) {
            // 回补失败只能留日志 + 靠补偿表/人工对账，不能把原始异常盖掉
            log.error("回滚商品库存失败，需人工核对，productId: {}, quantity: {}", productId, quantity);
        }
    }
}

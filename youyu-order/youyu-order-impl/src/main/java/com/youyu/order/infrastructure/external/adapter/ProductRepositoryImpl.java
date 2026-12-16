package com.youyu.order.infrastructure.external.adapter;

import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.exception.GenericErrorCode;
import com.youyu.common.exception.RemoteFaultException;
import com.youyu.common.exception.RemoteResults;
import com.youyu.common.model.Result;
import com.youyu.order.api.constant.OrderI18nKey;
import com.youyu.order.domain.repository.ProductRepository;
import com.youyu.product.api.client.ProductFeignClient;
import com.youyu.product.api.dto.ProductDetailDTO;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * 商品仓储实现：封装 ProductFeignClient，隔离外部 DTO。
 * <p>
 * 200 + 业务码由调用点处理（unwrap / 按码分支 / passThrough）；非 2xx 由全局 FeignException 处理器转 500。
 */
@Slf4j
@Repository
public class ProductRepositoryImpl implements ProductRepository {

    @Resource
    private ProductFeignClient productFeignClient;

    /** 整组透传：200 + 业务码原样抛出。 */
    @Override
    public Optional<ProductDetailDTO> findById(Long productId) {
        log.info("查询商品详情，productId: {}", productId);
        ProductDetailDTO product = RemoteResults.unwrap(productFeignClient.getProductDetail(productId));
        return Optional.ofNullable(product);
    }

    /** 业务码映射：仅把下游库存不足换成订单域文案，其它失败原样抛出。 */
    @Override
    public void deductStock(Long productId, Integer quantity, String orderNo) {
        log.info("扣减商品库存，productId: {}, quantity: {}, orderNo: {}", productId, quantity, orderNo);

        try {
            Boolean deducted = RemoteResults.unwrap(
                    productFeignClient.deductStock(productId, quantity, orderNo));
            if (!Boolean.TRUE.equals(deducted)) {
                // 返回 false 而不是异常：同样包装成订单域语义
                throw stockInsufficient();
            }
        } catch (RemoteFaultException e) {
            // 下游明确是库存不足 → 换成订单域文案（码沿用通用 409002，文案用订单自己的 key）
            if (GenericErrorCode.STOCK_INSUFFICIENT.code().equals(e.code())) {
                log.warn("商品服务返回库存不足，包装为订单域语义，productId={}, remoteMessage={}",
                        productId, e.getMessage());
                throw stockInsufficient();
            }
            // 其他失败（参数、故障等）不假装成库存不足，原样透传
            throw e;
        }
    }

    /** 直接透传下游文案，不做本地 i18n。 */
    @Override
    public ProductDetailDTO requireProductDetail(Long productId) {
        log.info("查询商品详情（远端文案透传），productId: {}", productId);
        Result<ProductDetailDTO> result = productFeignClient.getProductDetail(productId);
        if (result == null) {
            // 下游返回空（解析失败 / 无响应）：按 500 兜底，用本地码表文案
            throw RemoteFaultException.serverFault(GenericErrorCode.INTERNAL_ERROR, null);
        }
        if (!result.isSuccess()) {
            // 直接用下游 code + 下游已渲染文案，不用本地 i18n key 重新翻译
            throw RemoteFaultException.passThrough(result);
        }
        return result.getData();
    }

    /** 回补失败只记日志，留给补偿表 / 人工核对，不覆盖主流程异常。 */
    @Override
    public void rollbackStock(Long productId, Integer quantity, String orderNo) {
        try {
            Result<Void> result = productFeignClient.rollbackStock(productId, quantity, orderNo);
            if (result == null || !result.isSuccess()) {
                log.error("回滚商品库存失败，需人工核对，productId: {}, quantity: {}", productId, quantity);
            }
        } catch (Exception e) {
            log.error("回滚商品库存调用失败，需人工核对，productId: {}, quantity: {}", productId, quantity, e);
        }
    }

    private static BusinessFaultException stockInsufficient() {
        return BusinessFaultException.withKey(
                GenericErrorCode.STOCK_INSUFFICIENT, OrderI18nKey.ORDER_STOCK_INSUFFICIENT);
    }
}

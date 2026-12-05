package com.youyu.seckill.infrastructure.external.adapter;

import com.youyu.common.model.Result;
import com.youyu.product.api.client.ProductFeignClient;
import com.youyu.product.api.dto.ProductDetailDTO;
import com.youyu.seckill.domain.repository.ProductRepository;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * 商品仓储实现（基础设施层 - Adapter）
 * <p>
 * 把 {@link ProductFeignClient} 适配成领域层需要的 {@link ProductRepository} 端口，
 * 隔离外部 DTO。
 * <p>
 * 只把「商品不存在」翻译成空 Optional；调用失败（商品服务宕机 / 超时）如实抛出——
 * 吞掉异常返回空会让上层报「商品不存在」，把基础设施故障伪装成业务错误。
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
        return Optional.of(result.getData());
    }
}

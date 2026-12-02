package com.youyu.product.interfaces.controller.internal;

import com.youyu.common.model.Result;
import com.youyu.product.api.client.ProductFeignClient;
import com.youyu.product.api.dto.ProductDetailDTO;
import com.youyu.product.application.service.ProductApplicationService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import jakarta.annotation.Resource;

/**
 * 商品内部接口（Feign 服务间调用）
 * <p>
 * <b>不要加 {@code @Permission}</b>：由 {@code ProductFeignClient} 在服务间调用，没有登录上下文。
 * 隔离靠网关不路由 {@code /internal/**}。
 */
@Slf4j
@RestController
@RequestMapping("/internal/product")
public class InternalProductController implements ProductFeignClient {

    @Resource
    private ProductApplicationService productApplicationService;
    @GetMapping("/detail")
    public Result<ProductDetailDTO> getProductDetail(@RequestParam("productId") Long productId) {
        ProductDetailDTO productDetail = productApplicationService.getProductDetail(productId);
        return Result.success(productDetail);
    }
}

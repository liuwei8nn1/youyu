package com.youyu.product.interfaces.controller.internal;

import com.youyu.common.model.Result;
import com.youyu.framework.context.MerchantContextHolder;
import com.youyu.product.api.client.ProductFeignClient;
import com.youyu.product.api.dto.ProductDetailDTO;
import com.youyu.product.application.service.ProductApplicationService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import jakarta.annotation.Resource;

/**
 * 商品内部接口（Feign 服务间调用）
 * <p>
 * <b>不要加 {@code @Permission}</b>：由 {@code ProductFeignClient} 在服务间调用，没有登录上下文。
 * 隔离靠网关不路由 {@code /internal/**}。
 * <p>
 * 这里统一用 {@link MerchantContextHolder#callAsPlatform} 声明平台作用域：调用方可能是
 * MQ 消费线程（如订单超时回补库存），线程上没有登录上下文。不声明的话，
 * {@code MerchantScopedRepositoryImpl} 会 fail closed 抛「无登录上下文」，表现为
 * 「秒杀订单建不出来 / 库存回补失败」——而根因只是身份没传过来。
 */
@Slf4j
@RestController
@RequestMapping("/internal/product")
public class InternalProductController implements ProductFeignClient {

    @Resource
    private ProductApplicationService productApplicationService;

    @GetMapping("/detail")
    public Result<ProductDetailDTO> getProductDetail(@RequestParam("productId") Long productId) {
        return MerchantContextHolder.callAsPlatform(
                () -> Result.success(productApplicationService.getProductDetail(productId)));
    }

    @PostMapping("/deductStock")
    public Result<Boolean> deductStock(@RequestParam("productId") Long productId,
                                       @RequestParam("quantity") Integer quantity,
                                       @RequestParam(value = "orderNo", required = false) String orderNo) {
        return MerchantContextHolder.callAsPlatform(
                () -> Result.success(productApplicationService.deductStock(productId, quantity, orderNo)));
    }

    @PostMapping("/rollbackStock")
    public Result<Void> rollbackStock(@RequestParam("productId") Long productId,
                                      @RequestParam("quantity") Integer quantity,
                                      @RequestParam(value = "orderNo", required = false) String orderNo) {
        MerchantContextHolder.runAsPlatform(
                () -> productApplicationService.rollbackStock(productId, quantity, orderNo));
        return Result.success();
    }
}

package com.youyu.product.api.client;

import com.youyu.common.model.Result;
import com.youyu.product.api.dto.ProductDetailDTO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * 商品服务 Feign 客户端（服务间调用）
 * <p>
 * 用于其他微服务调用 product-service 提供的商品查询接口。
 * <p>
 * <b>path 必须是 Controller 的短路径</b>，不是网关对外路径。Feign 走
 * {@code service.url.product-service}（服务发现/直连），<b>不经过网关</b>，
 * 因此不适用网关的 {@code StripPrefix} 剥离规则。
 * <p>
 * 对齐 {@code InternalProductController} 的短路径 {@code /internal/product}。
 * <p>
 * 工作模式:
 * - 如果配置了 service.url.product-service: 直接使用该 URL(K8s 环境,负载均衡由 K8s 处理)
 * - 如果未配置 service.url.product-service: 使用 name 从注册中心查找(传统微服务架构,客户端负载均衡)
 */
@FeignClient(name = "product-service", path = "/internal/product", url = "${service.url.product-service:}")
public interface ProductFeignClient {

    /**
     * 根据商品ID查询商品详情
     *
     * @param productId 商品ID
     * @return 商品详情
     */
    @GetMapping("/detail")
    Result<ProductDetailDTO> getProductDetail(@RequestParam("productId") Long productId);

    /**
     * 扣减商品库存（下单用）
     * <p>
     * 由数据库扣减，靠 {@code stock >= quantity} 保证不会扣成负数；库存不足返回失败。
     *
     * @param productId 商品ID
     * @param quantity  扣减数量
     * @param orderNo   订单号（写入库存流水，便于对账；异步补调可为空）
     * @return 是否扣减成功
     */
    @PostMapping("/deductStock")
    Result<Boolean> deductStock(@RequestParam("productId") Long productId,
                                @RequestParam("quantity") Integer quantity,
                                @RequestParam(value = "orderNo", required = false) String orderNo);

    /**
     * 回滚商品库存（下单落库失败、订单超时取消时回补）
     *
     * @param productId 商品ID
     * @param quantity  回补数量
     * @param orderNo   订单号（写入库存流水，与扣减流水对应）
     */
    @PostMapping("/rollbackStock")
    Result<Void> rollbackStock(@RequestParam("productId") Long productId,
                               @RequestParam("quantity") Integer quantity,
                               @RequestParam(value = "orderNo", required = false) String orderNo);
}

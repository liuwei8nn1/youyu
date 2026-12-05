package com.youyu.order.api.client;


import com.youyu.common.model.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * 订单服务 Feign 客户端（服务间调用）
 * <p>
 * 用于其他微服务调用 order-service 提供的订单能力。
 * <p>
 * <b>path 必须是 Controller 的短路径</b>，不是网关对外路径。Feign 走
 * {@code service.url.order-service}（服务发现/直连），<b>不经过网关</b>，
 * 因此不适用网关的 {@code StripPrefix} 剥离规则。
 * <p>
 * 对齐 {@code InternalOrderController} 的短路径 {@code /internal/orders}。
 * <p>
 * 工作模式:
 * - 如果配置了 service.url.order-service: 直接使用该 URL(K8s 环境,负载均衡由 K8s 处理)
 * - 如果未配置 service.url.order-service: 使用 name 从注册中心查找(传统微服务架构,客户端负载均衡)
 * <p>
 * <b>没有「同步建秒杀订单」接口</b>：订单ID必须沿用秒杀服务扣库存时生成的「排队单号」，
 * 否则顾客手上的号查不到订单，也没有幂等依据。秒杀建单链路是
 * 秒杀服务扣 Redis 库存 → MQ → {@code SeckillOrderConsumer} 建单。
 */
@FeignClient(name = "order-service", path = "/internal/orders", url = "${service.url.order-service:}")
public interface OrderFeignClient {

    /**
     * 统计某商品下未完成的订单数（待支付 / 已支付 / 已发货）
     * <p>
     * 供商品服务删除商品前校验：还有未完成订单时不允许删。
     *
     * @param productId 商品ID
     * @return 未完成订单数
     */
    @GetMapping("/countUnfinished")
    Result<Long> countUnfinishedByProduct(@RequestParam("productId") Long productId);
}

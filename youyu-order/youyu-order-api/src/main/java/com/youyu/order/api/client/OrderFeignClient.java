package com.youyu.order.api.client;


import com.youyu.common.model.Result;
import com.youyu.order.api.dto.OrderSummaryDTO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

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
@FeignClient(name = "order-service", path = "/internal/orders", url = "${service.url.order-service:}",
        configuration = OrderFeignConfiguration.class)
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

    /**
     * 查询用户最近的订单摘要（面向 AI 上下文注入）。
     * <p>
     * 数据边界由调用方保证：只应在服务间调用时传入已鉴权的 userId；
     * 订单服务侧按 {@code user_id} 过滤，只返回本人订单；返回字段为白名单，不含收货地址、电话、支付流水号。
     *
     * @param userId 用户ID（由调用方从登录态取，不接受客户端入参）
     * @param limit  最多返回条数（订单服务侧会夹在 1-50）
     * @return 订单摘要列表（按创建时间倒序）
     */
    @GetMapping("/listByUser")
    Result<List<OrderSummaryDTO>> listByUser(
            @RequestParam("userId") Long userId,
            @RequestParam(value = "limit", defaultValue = "10") int limit);
}

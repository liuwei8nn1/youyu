package com.youyu.order.interfaces.controller.internal;

import com.youyu.common.model.Result;
import com.youyu.order.api.client.OrderFeignClient;
import com.youyu.order.api.dto.SeckillOrderCreateRequest;
import com.youyu.order.application.service.OrderApplicationService;
import com.youyu.order.domain.model.Order;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 订单内部接口（Feign 服务间调用）
 * <p>
 * <b>不要加 {@code @Permission}</b>：由 {@code OrderFeignClient} 在服务间调用，没有登录上下文。
 * 隔离靠网关不路由 {@code /internal/**}。
 * <p>
 * 注意：当前秒杀下单链路已改为 MQ 异步（{@code SeckillOrderConsumer}），
 * 本端点保留用于同步回退场景。
 */
@Slf4j
@RestController
@RequestMapping("/internal/orders")
@RequiredArgsConstructor
public class InternalOrderController implements OrderFeignClient {

    private final OrderApplicationService orderApplicationService;

    @PostMapping("/createSeckill")
    public Result<Long> createSeckillOrder(@RequestBody SeckillOrderCreateRequest request) {
        log.info("收到秒杀订单创建请求，userId: {}, productId: {}", request.getUserId(), request.getProductId());
        Order order = orderApplicationService.createSeckillOrder(
                request.getUserId(), request.getProductId(), request.getQuantity(),
                request.getAmount(), request.getActivityId());
        return Result.success(order.getId());
    }
}

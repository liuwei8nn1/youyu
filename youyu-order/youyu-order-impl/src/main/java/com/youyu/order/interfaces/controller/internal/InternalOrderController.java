package com.youyu.order.interfaces.controller.internal;

import com.youyu.common.model.Result;
import com.youyu.framework.context.MerchantContextHolder;
import com.youyu.order.api.client.OrderFeignClient;
import com.youyu.order.application.service.OrderApplicationService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import jakarta.annotation.Resource;

/**
 * 订单内部接口（Feign 服务间调用）
 * <p>
 * <b>不要加 {@code @Permission}</b>：由 {@code OrderFeignClient} 在服务间调用，没有登录上下文。
 * 隔离靠网关不路由 {@code /internal/**}。
 * <p>
 * 秒杀建单不在这里：订单ID必须沿用秒杀服务生成的「排队单号」，
 * 走的是「扣 Redis 库存 → MQ → {@code SeckillOrderConsumer}」，没有同步入口。
 */
@Slf4j
@RestController
@RequestMapping("/internal/orders")
public class InternalOrderController implements OrderFeignClient {

    @Resource
    private OrderApplicationService orderApplicationService;

    /**
     * 统计商品下未完成订单数（商品服务删除前校验）
     * <p>
     * 服务间调用没有登录上下文，必须显式声明平台作用域，否则仓储会 fail closed。
     */
    @GetMapping("/countUnfinished")
    public Result<Long> countUnfinishedByProduct(@RequestParam("productId") Long productId) {
        return MerchantContextHolder.callWithoutTenantScope(
                () -> Result.success(orderApplicationService.countUnfinishedOrdersByProduct(productId)));
    }
}

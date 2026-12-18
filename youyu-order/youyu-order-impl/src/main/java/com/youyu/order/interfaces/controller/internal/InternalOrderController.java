package com.youyu.order.interfaces.controller.internal;

import com.youyu.common.i18n.AssertParam;
import com.youyu.common.model.Result;
import com.youyu.framework.context.MerchantContextHolder;
import com.youyu.order.api.client.OrderFeignClient;
import com.youyu.order.api.constant.OrderI18nKey;
import com.youyu.order.api.dto.OrderSummaryDTO;
import com.youyu.order.application.service.OrderApplicationService;
import java.util.List;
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

    /**
     * 按用户查询最近订单摘要（面向 AI 上下文注入）。
     * <p>
     * <b>不鉴权</b>：服务间调用，数据边界由调用方（AI 服务）保证；
     * 调用方传入的 userId 已在 AI 服务的 Controller 中通过登录态校验。
     */
    @GetMapping("/listByUser")
    public Result<List<OrderSummaryDTO>> listByUser(@RequestParam("userId") Long userId,
                                                    @RequestParam(value = "limit", defaultValue = "10") int limit) {
        // 内部接口不挂 @Permission，但必须校验入参：userId 由 AI 服务从登录态解析后透传
        AssertParam.assertTrue(userId != null && userId > 0, OrderI18nKey.ORDER_USER_ID_REQUIRED);
        return MerchantContextHolder.callWithoutTenantScope(
                () -> Result.success(orderApplicationService.listByUser(userId, limit)));
    }
}

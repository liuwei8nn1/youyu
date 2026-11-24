package com.youyu.order.interfaces.controller;

import com.youyu.auth.api.model.Permission;
import com.youyu.common.model.Result;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.order.application.service.OrderApplicationService;
import com.youyu.order.interfaces.vo.OrderVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

/**
 * 订单接口（对外）
 * <p>
 * 对外入口 {@code /api/orders/**}（网关 {@code order-service} 路由
 * {@code Path=/api/orders/**} + {@code StripPrefix=2} 剥掉 {@code /api/orders}）。
 * <p>
 * <b>不写类级 {@code @RequestMapping}</b>：网关已用 {@code /api/orders} 占掉「服务」层，
 * 再写一遍 {@code /orders} 会让实际路径变成 {@code /api/orders/orders/xxx}（5 层），
 * 与 user/auth 服务的 4 层模型不一致。类级留空后，方法级映射即下游实际路径。
 * <p>
 * 路径约定见 {@code docs/规范/开发规范.md}「接口路径规范」：方法级单段、标识符走参数。
 * <p>
 * 下单人不接受 userId 入参，取自登录上下文；查单可见范围由
 * {@code OrderApplicationService} 判定。
 */
@Slf4j
@RestController
@Permission(Permission.LOGIN)
@RequiredArgsConstructor
public class OrderController {

    private final OrderApplicationService orderApplicationService;

    /**
     * 创建普通订单
     *
     * @param productId 商品ID
     * @param quantity  购买数量
     * @return 订单信息
     */
    @PostMapping("/create")
    public Result<OrderVO> createOrder(@RequestParam Long productId,
                                        @RequestParam Integer quantity) {
        Long userId = UserContextHolder.requireUserId();
        log.info("收到普通订单创建请求，userId: {}, productId: {}, quantity: {}",
            userId, productId, quantity);

        try {
            OrderVO order = orderApplicationService.createOrder(userId, productId, quantity);
            log.info("普通订单创建成功，orderId: {}, orderNo: {}", order.getId(), order.getOrderNo());
            return Result.success(order);
        } catch (Exception e) {
            log.error("普通订单创建失败", e);
            return Result.error(e.getMessage());
        }
    }

    /**
     * 根据订单ID查询订单
     *
     * @param orderId 订单ID
     * @return 订单信息
     */
    @GetMapping("/detail")
    public Result<OrderVO> getOrderById(@RequestParam Long orderId) {
        log.debug("查询订单，orderId: {}", orderId);

        try {
            OrderVO order = orderApplicationService.getOrderById(orderId);
            return Result.success(order);
        } catch (Exception e) {
            log.error("查询订单失败，orderId: {}", orderId, e);
            return Result.error(e.getMessage());
        }
    }

    /**
     * 根据订单号查询订单
     *
     * @param orderNo 订单号
     * @return 订单信息
     */
    @GetMapping("/detailByNo")
    public Result<OrderVO> getOrderByOrderNo(@RequestParam String orderNo) {
        log.debug("查询订单，orderNo: {}", orderNo);

        try {
            OrderVO order = orderApplicationService.getOrderByOrderNo(orderNo);
            return Result.success(order);
        } catch (Exception e) {
            log.error("查询订单失败，orderNo: {}", orderNo, e);
            return Result.error(e.getMessage());
        }
    }
}

package com.youyu.order.interfaces.controller;

import com.youyu.common.model.Result;
import com.youyu.order.application.service.OrderApplicationService;
import com.youyu.order.interfaces.vo.OrderVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

/**
 * 订单控制器（接口层）
 * 负责处理所有订单相关的 HTTP 请求
 */
@Slf4j
@RestController
/**
 * 订单接口（对外）
 * <p>
 * 路径为短路径 {@code /orders}，对外入口是 {@code /api/orders/**}
 * （网关 {@code order-service} 路由 {@code Path=/api/orders/**} + {@code StripPrefix=2}）。
 * <p>
 * 原为 {@code /api/orders}，与网关规则冲突：网关已剥掉 {@code /api/orders}，
 * 下游收到的是 {@code /create} 这类相对路径，拼不上 {@code /api/orders} 前缀，实际 404。
 */
@RequestMapping("/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderApplicationService orderApplicationService;

    /**
     * 创建普通订单
     *
     * @param userId    用户ID
     * @param productId 商品ID
     * @param quantity  购买数量
     * @return 订单信息
     */
    @PostMapping("/create")
    public Result<OrderVO> createOrder(@RequestParam Long userId,
                                        @RequestParam Long productId,
                                        @RequestParam Integer quantity) {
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
    @GetMapping("/{orderId}")
    public Result<OrderVO> getOrderById(@PathVariable Long orderId) {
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
    @GetMapping("/no/{orderNo}")
    public Result<OrderVO> getOrderByOrderNo(@PathVariable String orderNo) {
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

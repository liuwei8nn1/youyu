package com.youyu.order.interfaces.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.youyu.auth.api.model.Permission;
import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.context.UserType;
import com.youyu.common.exception.PermissionException;
import com.youyu.common.i18n.I18N;
import com.youyu.common.model.Result;
import com.youyu.order.api.constant.OrderI18nKey;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.framework.context.web.resolver.ProxyRequest;
import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.order.application.dto.OrderQueryRequest;
import com.youyu.order.application.dto.CreateOrderRequest;
import jakarta.validation.Valid;
import com.youyu.order.application.service.OrderApplicationService;
import com.youyu.order.interfaces.vo.OrderVO;
import com.youyu.order.interfaces.vo.PayResultVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;
import jakarta.annotation.Resource;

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
@Tag(name = "订单", description = "订单接口（对外）")
@RestController
@Permission(Permission.LOGIN)
public class OrderController {

    @Resource
    private OrderApplicationService orderApplicationService;

    /**
     * 分页查询订单（管理端列表）
     * <p>
     * 边界来自登录身份：商户员工只看本商户、平台员工只看平台自营（{@code merchant_id = 0}），
     * 由租户插件在 SQL 层追加，不靠前端传参。
     *
     * @param q       分页上下文（page / pageSize）
     * @param request 查询条件
     * @return 订单分页结果
     */
    @Operation(summary = "分页查询订单", description = "可见范围 = 当前商户边界（商户员工本店、平台员工自营 0）")
    @GetMapping("/list")
    @Permission(value = "order:view", userType = UserType.STAFF)
    public Result<Page<OrderVO>> listOrders(ProxyRequest q, OrderQueryRequest request) {
        return Result.success(orderApplicationService.listOrders(q.getPage(), request));
    }

    /**
     * 总台按商户查询订单（只读）
     * <p>
     * 与 {@code /list} 分开的理由：{@code /list} 的边界来自登录身份，这条的边界来自入参。
     *
     * @param q          分页上下文（page / pageSize）
     * @param merchantId 目标商户ID（必须是入驻商户，{@code > 0}）
     * @param request    查询条件
     * @return 该商户的订单分页结果
     */
    @Operation(summary = "按商户查询订单（总台）", description = "平台专属只读入口，不改变登录身份自己的边界")
    @GetMapping("/platformList")
    @Permission(value = "platform:order:view", userType = UserType.STAFF)
    public Result<Page<OrderVO>> listPlatformOrders(ProxyRequest q,
                                                    @RequestParam("merchantId") Long merchantId,
                                                    OrderQueryRequest request) {
        // merchantId 缺失由 Spring 的必填参数校验挡掉（400）；0 是平台自营，不是「某个入驻商户」
        if (merchantId <= 0) {
            throw new IllegalArgumentException(I18N.msg(OrderI18nKey.ORDER_MERCHANT_ID_INVALID));
        }
        // 权限码是第一道闸（platform:order:view 只授平台角色）；这里再确认身份，
        // 权限码被误授时也不会变成跨商户读通道
        if (!UserContextHolder.getUserInfo().isPlatformStaff()) {
            throw new PermissionException(I18N.msg(BaseI18nKey.PLATFORM_STAFF_ONLY));
        }
        return Result.success(orderApplicationService.listPlatformOrders(q.getPage(), merchantId, request));
    }

    /**
     * 创建普通订单
     *
     * @param request 商品、数量和选定的收货地址
     * @return 订单信息
     */
    @Operation(summary = "创建普通订单", description = "校验所选地址归属，并保存提交时的收货地址快照")
    @PostMapping("/create")
    public Result<OrderVO> createOrder(@Valid @RequestBody CreateOrderRequest request) {
        Long userId = UserContextHolder.requireUserId();
        OrderVO order = orderApplicationService.createOrder(userId, request);
        return Result.success(order);
    }

    /**
     * 根据订单ID查询订单
     *
     * @param orderId 订单ID
     * @return 订单信息
     */
    @Operation(summary = "根据订单ID查询订单")
    @GetMapping("/detail")
    public Result<OrderVO> getOrderById(@RequestParam Long orderId) {
        log.debug("查询订单，orderId: {}", orderId);

        return Result.success(orderApplicationService.getOrderById(orderId));
    }

    /**
     * 支付订单（Mock）
     * <p>
     * 订单号尾数为奇数则支付成功、偶数则模拟失败；失败不改订单状态。
     * 只允许订单所属顾客支付本人订单。
     *
     * @param orderId 订单ID
     * @return 支付结果
     */
    @Operation(summary = "支付订单（模拟）")
    @PostMapping("/pay")
    public Result<PayResultVO> pay(@RequestParam Long orderId) {
        Long userId = UserContextHolder.requireUserId();
        return Result.success(orderApplicationService.payOrder(orderId, userId));
    }

    /**
     * 根据订单号查询订单
     *
     * @param orderNo 订单号
     * @return 订单信息
     */
    @Operation(summary = "根据订单号查询订单")
    @GetMapping("/detailByNo")
    public Result<OrderVO> getOrderByOrderNo(@RequestParam String orderNo) {
        log.debug("查询订单，orderNo: {}", orderNo);

        return Result.success(orderApplicationService.getOrderByOrderNo(orderNo));
    }
}

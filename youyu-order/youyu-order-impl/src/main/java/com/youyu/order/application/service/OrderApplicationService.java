package com.youyu.order.application.service;

import com.youyu.common.exception.GenericErrorCode;
import com.youyu.order.api.constant.OrderErrorCode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

import com.youyu.basics.api.operlog.dto.OperLogMessage;
import com.youyu.basics.sdk.operlog.OperLogParams;
import com.youyu.basics.sdk.operlog.OperLogPublisher;
import com.youyu.common.context.UserInfo;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.util.CheckDigitUtil;
import com.youyu.framework.context.MerchantContextHolder;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.order.api.dto.OrderSummaryDTO;
import com.youyu.order.api.dto.SeckillOrderTimeoutMessage;
import com.youyu.order.application.dto.CreateOrderRequest;
import com.youyu.order.application.dto.OrderQueryRequest;
import com.youyu.order.api.constant.OrderI18nKey;
import com.youyu.order.domain.command.SeckillOrderCreateCmd;
import com.youyu.order.domain.model.*;
import com.youyu.order.domain.query.OrderQuery;
import com.youyu.order.domain.repository.*;
import com.youyu.order.domain.service.OrderDomainService;
import com.youyu.order.infrastructure.messaging.*;
import com.youyu.order.infrastructure.metrics.OrderMetrics;
import com.youyu.order.interfaces.converter.OrderConverter;
import com.youyu.order.interfaces.vo.OrderVO;
import com.youyu.order.interfaces.vo.PayResultVO;
import com.youyu.product.api.dto.ProductDetailDTO;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import com.youyu.common.exception.BusinessFaultException;

@Slf4j
@Service
public class OrderApplicationService {

    @Resource
    private OrderDomainService orderDomainService;
    @Resource
    private OrderRepository orderRepository;
    @Resource
    private OrderTimeoutMessageProducer orderTimeoutMessageProducer;
    @Resource
    private NormalStockRollbackMessageProducer normalStockRollbackMessageProducer;
    @Resource
    private SeckillStockRollbackMessageProducer seckillStockRollbackMessageProducer;
    @Resource
    private UserRepository userRepository;      // ← 依赖领域层接口
    @Resource
    private ProductRepository productRepository; // ← 依赖领域层接口
    @Resource
    private PaymentGateway paymentGateway;
    @Resource
    private OperLogPublisher operLogPublisher;
    /** 订单漏斗指标（支付结果、超时关单） */
    @Resource
    private OrderMetrics orderMetrics;

    /**
     * 创建普通订单（应用层编排）
     * <p>
     * 职责：
     * 1. 查询商品详情(HTTP同步调用 product-service)
     * 2. 查询用户收货地址(HTTP同步调用 user-service)
     * 3. 调用领域服务创建订单
     * 4. 保存订单到数据库
     * 5. 发送订单超时延时消息
     *
     * @param userId    用户ID
     * @param request 商品、数量和选定的收货地址
     * @return 订单视图对象
     */
    @Transactional(rollbackFor = Exception.class)
    public OrderVO createOrder(Long userId, CreateOrderRequest request) {
        Long productId = request.getProductId();
        Integer quantity = request.getQuantity();
        log.info("普通订单创建开始，userId: {}, productId: {}, quantity: {}", userId, productId, quantity);

        // 1. 查询商品详情
        ProductDetailDTO product = productRepository.findById(productId)
            .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, OrderI18nKey.ORDER_PRODUCT_NOT_FOUND,  productId));

        // 2. 查询本人选定的收货地址，固定本次订单的地址快照
        ShippingAddress shippingAddress = userRepository.findAddress(userId, request.getAddressId())
            .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, OrderI18nKey.ORDER_ADDRESS_NOT_FOUND,  userId));

        // 3. 先生成订单（拿到订单号和 ID），再扣库存：
        //    库存流水要记「哪一单扣的」，订单号必须先在手里；反过来先扣再建单，
        //    流水只能留空 order_no，出了差异没法对账
        Order order = orderDomainService.createNormalOrder(
            userId, productId, product.getProductName(), product.getMerchantId(),
            quantity, product.getPrice(), shippingAddress
        );

        // 4. 扣减商品库存（地址校验之后、落库之前：前置失败不该先把库存吃掉）
        // 远程扣减不参与本地事务：后续落库失败只会「少卖」，不会出现负库存；
        // 超时回滚会再加回来，所以必须扣
        productRepository.deductStock(productId, quantity, order.getOrderNo());

        // 5. 落库 + 发超时消息：扣库存之后任何一步失败，都必须把刚扣的库存补回去
        //    （落库失败要补，否则用户重试会再扣一次；超时消息发不出去也要补，
        //     因为事务回滚后订单并不存在，扣掉的库存就成了永久差额）
        try {
            // 顾客下单没有商户归属：按订单所属商户声明作用域，租户表落库才不会 fail closed
            MerchantContextHolder.runAsMerchant(order.getMerchantId(), () -> orderRepository.save(order));
            // 带商户号：消费端据此恢复商户作用域
            orderTimeoutMessageProducer.sendOrderTimeoutMessage(
                order.getId(),
                userId,
                order.getMerchantId(),
                productId,
                quantity,
                "NORMAL",
                null
            );
        } catch (RuntimeException e) {
            log.error("订单落库/发送超时消息失败，回补商品库存，productId: {}, orderNo: {}",
                    productId, order.getOrderNo(), e);
            productRepository.rollbackStock(productId, quantity, order.getOrderNo());
            throw e;
        }

        log.info("普通订单创建成功，orderId: {}, orderNo: {}, amount: {}", 
            order.getId(), order.getOrderNo(), order.getAmount());
        return OrderConverter.INSTANCE.toVO(order);
    }

    /**
     * 创建秒杀订单（供 MQ 消费者调用）
     * <p>
     * 职责：
     * 1. 幂等：同一条消息重复消费直接返回已有订单
     * 2. 使用秒杀提交时随消息传入的地址快照
     * 3. 回源商品补齐商户归属与名称快照(HTTP同步调用 product-service)
     * 4. 调用领域服务创建订单(价格已从 MQ 消息中获取)
     * 5. 扣减商品库存(yy_product.stock，与秒杀配额是两套账)
     * 6. 保存订单到数据库
     * 7. 发送订单超时延时消息
     *
     * @param cmd 秒杀建单命令（{@code orderId} / {@code merchantId} 等必填字段由消息契约保证）
     * @return 订单聚合根
     */
    @Transactional(rollbackFor = Exception.class)
    public Order createSeckillOrder(SeckillOrderCreateCmd cmd) {
        log.info("秒杀订单创建开始，orderId: {}, userId: {}, productId: {}, activityId: {}",
                cmd.orderId(), cmd.userId(), cmd.productId(), cmd.activityId());

        // 0. 幂等：订单ID由秒杀服务生成（也是返回给顾客的排队单号），重复消费同一条消息时直接返回已有订单，
        //    不要重复查地址/商品，更不要重复发超时消息。
        //    这里用无边界按主键查：消息里的 merchantId 万一与订单不一致，带边界会查不到，
        //    进而判成「未落库」→ 回滚库存 → 订单在、货退回，超卖
        Order existing = orderRepository.findByIdIgnoreScope(cmd.orderId()).orElse(null);
        if (existing != null) {
            log.info("秒杀订单已存在，跳过重复消费，orderId: {}", cmd.orderId());
            return existing;
        }

        // 2. 查商品拿商户归属与名称（价格已从 MQ 消息中拿到，商户归属/名称拿不到，只能再查一次）
        ProductDetailDTO product = productRepository.findById(cmd.productId())
            .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, OrderI18nKey.ORDER_PRODUCT_NOT_FOUND,  cmd.productId()));

        // 3. 调用领域服务创建订单
        Order order = orderDomainService.createSeckillOrder(cmd.toBuilder()
            .merchantId(product.getMerchantId())
            .productName(product.getProductName())
            // 秒杀单价 = 订单金额 / 数量（金额由秒杀服务按「秒杀价 × 数量」算出）
            .productPrice(unitPrice(cmd.amount(), cmd.quantity()))
            .build());

        // 4. 扣减商品库存
        //    秒杀扣的是 Redis 里的「秒杀配额」，yy_product.stock 才是真实可发库存；
        //    只扣前者的话商品库存永远不减，活动卖掉的货在商品侧仍算可售，会二次超卖。
        //    库存不足（活动配额 > 实际库存）会抛 BusinessFaultException，由消费者回滚秒杀配额
        productRepository.deductStock(cmd.productId(), cmd.quantity(), order.getOrderNo());

        // 5. 落库 + 发超时消息：与普通下单一致，扣库存之后任何一步失败都要补回库存，
        //    否则消息重试会再扣一次，商品库存越扣越少
        try {
            orderRepository.save(order);

            // 发送订单超时延时消息（5分钟后检查是否支付）
            orderTimeoutMessageProducer.sendOrderTimeoutMessage(
                order.getId(),
                cmd.userId(),
                order.getMerchantId(),
                cmd.productId(),
                cmd.quantity(),
                "SECKILL",
                cmd.activityId()
            );
        } catch (RuntimeException e) {
            log.error("秒杀订单落库/发送超时消息失败，回补商品库存，productId: {}, orderNo: {}",
                    cmd.productId(), order.getOrderNo(), e);
            productRepository.rollbackStock(cmd.productId(), cmd.quantity(), order.getOrderNo());
            throw e;
        }

        // 订单漏斗计数放在事务提交后：重复消费（幂等命中）不计数，事务回滚也不计数
        afterCommitMetric(orderMetrics::onOrderCreated);

        log.info("秒杀订单创建成功，orderId: {}, orderNo: {}", order.getId(), order.getOrderNo());
        return order;
    }

    /** 订单事务提交后再计数：幂等命中与回滚都不进漏斗 */
    private void afterCommitMetric(Runnable record) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    record.run();
                }
            });
        } else {
            record.run();
        }
    }

    /**
     * 秒杀订单建单失败后，人工回滚 Redis 秒杀配额
     * <p>
     * <b>当前无调用方，预留给死信重放运维接口</b>：消费者不再捕获异常回滚（见
     * {@code SeckillOrderConsumer}），失败消息重试耗尽进死信后，由运维判断是「重放」
     * 还是「放弃并回滚配额」。本方法就是后者的人工入口。
     * <p>
     * 只在「订单确实没落库」时回滚：如果订单已经存在，再退配额就是订单在、货也退回，
     * 直接超卖。因此重放前务必先确认订单状态，不要盲目回滚。
     *
     * @param cmd 秒杀建单命令（承载 orderId / userId / productId / quantity / activityId）
     */
    @Transactional(rollbackFor = Exception.class)
    public void rollbackSeckillStockIfOrderAbsent(SeckillOrderCreateCmd cmd) {
        if (orderRepository.findByIdIgnoreScope(cmd.orderId()).isPresent()) {
            log.info("订单已落库，不回滚秒杀库存，orderId: {}", cmd.orderId());
            return;
        }
        log.warn("秒杀订单创建失败且未落库，回滚 Redis 库存，orderId: {}, productId: {}",
                cmd.orderId(), cmd.productId());
        seckillStockRollbackMessageProducer.sendSeckillStockRollbackMessage(
            cmd.orderId(),
            cmd.userId(),
            cmd.productId(),
            cmd.quantity(),
            cmd.activityId()
        );
    }

    /**
     * 检查订单是否已支付
     *
     * @param orderId 订单ID
     * @return 是否已支付
     */
    public boolean isOrderPaid(Long orderId) {
        Order order = orderRepository.findById(orderId).orElse(null);
        if (order == null) {
            return false;
        }
        return order.isPaid();
    }

    /**
     * 处理订单超时（应用层编排）
     * <p>
     * 职责：
     * 1. 查询订单
     * 2. 非待支付状态直接跳过（已支付/已取消是正常现象）
     * 3. 条件更新为已取消（仅当仍为待支付）
     * 4. 回补库存：商品库存（两种订单都扣过）一律回补，
     *    秒杀订单额外回补 Redis 秒杀配额
     *
     * @param timeoutMessage 超时消息
     */
    @Transactional(rollbackFor = Exception.class)
    public void handleOrderTimeout(SeckillOrderTimeoutMessage timeoutMessage) {
        log.info("开始处理订单超时，orderId: {}, orderType: {}", 
            timeoutMessage.getOrderId(), timeoutMessage.getOrderType());
        
        // 1. 查询订单
        Order order = orderRepository.findById(timeoutMessage.getOrderId())
            .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, OrderI18nKey.ORDER_NOT_FOUND,  timeoutMessage.getOrderId()));

        // 2. 已支付 / 已取消的订单收到超时消息是正常现象（延时消息在下单时就发出去了），
        //    直接 ACK 返回：既不能重复取消，也不该让它重试进死信
        if (!order.isPendingPay()) {
            log.info("订单已不在待支付状态，跳过超时处理，orderId: {}, status: {}",
                    order.getId(), order.getStatus());
            return;
        }

        // 3. 条件更新为已取消：支付与超时并发时只有一个条件更新能成功。
        //    0 行说明支付刚刚抢先成功，直接跳过，绝不能回补库存
        if (!orderRepository.markTimeoutIfPending(order.getId())) {
            log.info("订单已被支付或取消，跳过超时处理，orderId: {}", order.getId());
            return;
        }

        // 审计：超时关单是订单侧唯一由系统触发的状态变更，必须留痕。
        // 消费线程没有登录上下文，操作人显式写 system（OperLogPublisher 只补空值）
        operLogPublisher.publish(OperLogMessage.builder()
                .module("order")
                .operation("订单超时取消")
                .merchantId(order.getMerchantId())
                .operatorName("system")
                .params(OperLogParams.of(Map.of(
                        "orderId", String.valueOf(order.getId()),
                        "orderNo", order.getOrderNo(),
                        "orderType", order.getOrderType())))
                .build());
        
        // 5. 回补库存（通过 MQ 异步通知）：
        //    两种订单下单时都扣了 yy_product.stock，这里都要回补；
        //    秒杀订单额外扣过 Redis 秒杀配额，还要通知 seckill-service 加回去，
        //    否则「货退回商品侧、秒杀配额却少一份」，活动余量越跑越少
        rollbackProductStock(
            timeoutMessage.getOrderId(),
            order.getOrderNo(),
            timeoutMessage.getProductId(),
            timeoutMessage.getQuantity()
        );
        if ("SECKILL".equals(timeoutMessage.getOrderType())) {
            rollbackSeckillOrderStock(timeoutMessage);
        }

        // 超时关单完成打点（订单漏斗末环：仅真正取消的订单计数，已支付/已取消的跳过不计）
        afterCommitMetric(() -> orderMetrics.onOrderTimeout(timeoutMessage.getOrderType()));

        log.info("订单超时处理完成，orderId: {}, orderType: {}",
            timeoutMessage.getOrderId(), timeoutMessage.getOrderType());
    }

    /**
     * 回补数据库商品库存（发送 MQ 消息，由 product-service 消费）
     *
     * @param orderId   订单ID
     * @param orderNo   订单号（库存流水要对得上单号）
     * @param productId 商品ID
     * @param quantity  回滚数量
     */
    private void rollbackProductStock(Long orderId, String orderNo, Long productId, Integer quantity) {
        log.info("发送商品库存回补消息，orderId: {}, orderNo: {}, productId: {}, quantity: {}",
            orderId, orderNo, productId, quantity);
        normalStockRollbackMessageProducer.sendNormalStockRollbackMessage(orderId, orderNo, productId, quantity);
        log.info("商品库存回补消息已预写，orderId: {}, productId: {}", orderId, productId);
    }

    /**
     * 回滚秒杀订单库存（发送 MQ 消息）
     */
    private void rollbackSeckillOrderStock(SeckillOrderTimeoutMessage timeoutMessage) {
        log.info("发送秒杀订单库存回滚消息，orderId: {}, activityId: {}",
                timeoutMessage.getOrderId(), timeoutMessage.getActivityId());
        seckillStockRollbackMessageProducer.sendSeckillStockRollbackMessage(
            timeoutMessage.getOrderId(),
            timeoutMessage.getUserId(),
            timeoutMessage.getProductId(),
            timeoutMessage.getQuantity(),
            timeoutMessage.getActivityId()
        );
        log.info("秒杀订单库存回滚消息已预写，orderId: {}, activityId: {}",
                timeoutMessage.getOrderId(), timeoutMessage.getActivityId());
    }

    /**
     * 按订单ID查询订单
     * <p>
     * <b>先取回、再判归属</b>：顾客没有商户归属，走商户边界只会得到 fail closed 的 500，
     * 而顾客看自己的订单本来就是合法请求。归属判定统一交给 {@link #canView}
     * （显式跨商户才全量 / 其余按当前商户边界 / 顾客限本人），仓储边界只在有商户身份时继续兜一层。
     *
     * @throws com.youyu.common.exception.BusinessFaultException 订单不存在或当前用户无权查看
     */
    public OrderVO getOrderById(Long orderId) {
        return findByIdForVisibility(orderId)
                .filter(this::canView)
                .map(OrderConverter.INSTANCE::toVO)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, OrderI18nKey.ORDER_NOT_VISIBLE));
    }

    /**
     * 按订单号查询订单
     *
     * @throws com.youyu.common.exception.BusinessFaultException 订单不存在或当前用户无权查看
     */
    public OrderVO getOrderByOrderNo(String orderNo) {
        AssertParam.assertTrue(CheckDigitUtil.validate(orderNo));
        return findByOrderNoForVisibility(orderNo)
                .filter(this::canView)
                .map(OrderConverter.INSTANCE::toVO)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, OrderI18nKey.ORDER_NOT_VISIBLE));
    }

    /**
     * 支付订单（Mock）
     * <p>
     * 规则：订单号尾数为奇数则成功、偶数则失败（见 {@code MockPaymentGateway}）。
     * 支付成功是业务结果，失败也是业务结果（不改订单状态），二者都正常返回；
     * 订单不存在 / 非本人 / 已取消 / 已超时才走异常。
     * <p>
     * 支付更新走条件更新：只有仍为「待支付」的订单才能改为已支付，
     * 与超时关单并发时谁先更新成功谁生效，避免互相覆盖。
     *
     * @param orderId 订单ID
     * @param userId  当前登录用户ID（只允许支付本人订单）
     * @return 支付结果
     */
    public PayResultVO payOrder(Long orderId, Long userId) {
        Order order = findByIdForVisibility(orderId)
                .filter(o -> Objects.equals(o.getUserId(), userId))
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, OrderI18nKey.ORDER_NOT_VISIBLE));

        // 已支付：幂等返回，不重复写流水
        if (order.isPaid()) {
            return buildPayResultVO(order, true, null);
        }
        if (Objects.equals(order.getStatus(), Order.STATUS_CANCELLED)) {
            throw BusinessFaultException.of(OrderErrorCode.ORDER_PAY_CANCELLED);
        }
        if (order.isExpired()) {
            throw BusinessFaultException.of(OrderErrorCode.ORDER_PAY_EXPIRED);
        }

        PayResult result = paymentGateway.pay(order);
        if (!result.success()) {
            orderMetrics.onPayResult(order.getOrderType(), false);
            // 模拟失败：不改状态、不写支付字段，等超时自动取消
            return buildPayResultVO(order, false, result.failureReason());
        }

        if (!orderRepository.markPaidIfPending(orderId, result.payChannel(), result.payNo(), result.payTime())) {
            // 并发：支付前订单刚被超时关单或已被另一笔支付成功。重读确认最终状态
            Order latest = findByIdForVisibility(orderId)
                    .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, OrderI18nKey.ORDER_NOT_FOUND,  orderId));
            if (latest.isPaid()) {
                return buildPayResultVO(latest, true, null);
            }
            if (Objects.equals(latest.getStatus(), Order.STATUS_CANCELLED)) {
                throw BusinessFaultException.of(OrderErrorCode.ORDER_PAY_CANCELLED);
            }
            throw BusinessFaultException.of(OrderErrorCode.ORDER_PAY_EXPIRED);
        }

        // 订单状态确实从待支付变成已支付后，才计一次支付成功；
        // 渠道返回成功但条件更新失败（并发关单/已支付）不算成功。
        orderMetrics.onPayResult(order.getOrderType(), true);

        PayResultVO vo = new PayResultVO();
        vo.setSuccess(true);
        vo.setOrderId(String.valueOf(order.getId()));
        vo.setOrderNo(order.getOrderNo());
        vo.setStatus(Order.STATUS_PAID);
        vo.setPayChannel(result.payChannel());
        vo.setPayNo(result.payNo());
        vo.setPayTime(result.payTime());
        log.info("订单支付成功，orderId: {}, orderNo: {}, payNo: {}",
                order.getId(), order.getOrderNo(), result.payNo());
        return vo;
    }

    /**
     * 组装支付结果视图对象
     */
    private PayResultVO buildPayResultVO(Order order, boolean success, String failureReason) {
        PayResultVO vo = new PayResultVO();
        vo.setSuccess(success);
        vo.setOrderId(String.valueOf(order.getId()));
        vo.setOrderNo(order.getOrderNo());
        vo.setStatus(order.getStatus());
        vo.setPayChannel(order.getPayChannel());
        vo.setPayNo(order.getPayNo());
        vo.setPayTime(order.getPayTime());
        vo.setFailureReason(failureReason);
        return vo;
    }

    /**
     * 取订单用于可见性判定：有商户身份走带边界的查询，顾客（无商户归属）走显式无边界查询
     */
    private Optional<Order> findByIdForVisibility(Long orderId) {
        return MerchantContextHolder.currentMerchantId() != null
                ? orderRepository.findById(orderId)
                : orderRepository.findByIdIgnoreScope(orderId);
    }

    /**
     * 同 {@link #findByIdForVisibility}，按订单号取
     */
    private Optional<Order> findByOrderNoForVisibility(String orderNo) {
        return MerchantContextHolder.currentMerchantId() != null
                ? orderRepository.findByOrderNo(orderNo)
                : orderRepository.findByOrderNoIgnoreScope(orderNo);
    }

    /**
     * 分页查询订单（管理端列表）
     * <p>
     * 可见范围 = 当前商户边界（商户员工本店、平台员工自营 {@code 0}），由租户插件在 SQL 层追加，
     * 这里不做二次过滤。平台要看某个入驻商户的订单走 {@link #listPlatformOrders}。
     *
     * @param page    分页参数
     * @param request 查询条件
     * @return 订单分页结果
     */
    public Page<OrderVO> listOrders(Page<?> page, OrderQueryRequest request) {
        return orderRepository.listPage(page, toQuery(request)).transform(OrderConverter.INSTANCE::toVO);
    }

    /**
     * 分页查询指定商户的订单（总台入口，只读）
     * <p>
     * 边界来自入参而不是登录身份：平台运营在总台查看入驻商户订单时用，不影响平台自营（{@code 0}）的边界。
     * 权限由 {@code platform:order:view} 单独控制，不占用商户侧的 {@code order:view}。
     *
     * @param page       分页参数
     * @param merchantId 目标商户ID（必须是入驻商户，{@code > 0}）
     * @param request    查询条件
     * @return 该商户的订单分页结果
     */
    public Page<OrderVO> listPlatformOrders(Page<?> page, Long merchantId, OrderQueryRequest request) {
        // 声明作用域而不是关掉边界：租户插件照常追加 merchant_id = 入参商户
        return MerchantContextHolder.callAsMerchant(merchantId,
                () -> orderRepository.listPage(page, toQuery(request)).transform(OrderConverter.INSTANCE::toVO));
    }

    private OrderQuery toQuery(OrderQueryRequest request) {
        return new OrderQuery(
                request.getOrderNo(),
                request.getStatus(),
                request.getOrderType(),
                request.getStartTime(),
                request.getEndTime()
        );
    }

    /**
     * 统计某商品下未完成的订单数（商品删除前校验）
     * <p>
     * 系统级查询，调用方需声明平台作用域（内部接口用 {@code callWithoutTenantScope} 包了）。
     */
    public long countUnfinishedOrdersByProduct(Long productId) {
        return orderRepository.countUnfinishedByProduct(productId);
    }

    /**
     * 订单可见范围：有商户边界（商户员工本店、平台员工自营 {@code 0}）限该商户 / 顾客限本人。
     * <p>
     * 身份来自登录上下文，不是请求参数。这是数据级判断，{@code @Permission} 替代不了。
     */
    private boolean canView(Order order) {
        if (MerchantContextHolder.isCrossMerchant()) {
            // 显式跨商户视角（系统任务/内部接口/跨商户总览）才允许看全部商户
            return true;
        }
        Long boundary = MerchantContextHolder.currentMerchantId();
        if (boundary == null) {
            // 顾客：只能看自己的订单
            return Objects.equals(order.getUserId(), UserContextHolder.getUserInfo().getUserId());
        }
        // 商户员工 / 平台自营（0）/ 总台按商户查询时声明的商户：只看该商户的订单
        return Objects.equals(order.getMerchantId(), boundary);
    }

    /**
     * 秒杀单价 = 订单金额 / 数量（金额由秒杀服务按「秒杀价 × 数量」算出，能整除）
     */
    private BigDecimal unitPrice(BigDecimal amount, Integer quantity) {
        if (amount == null || quantity == null || quantity <= 0) {
            return amount;
        }
        return amount.divide(new BigDecimal(quantity), 2, RoundingMode.HALF_UP);
    }

    /**
     * 查询用户最近的订单摘要（面向 AI 上下文注入）。
     * <p>
     * <b>不鉴权</b>：这是服务间调用接口，数据边界由调用方（AI 服务）保证：
     * AI 服务的 Controller 已从登录态取出 userId 后才传入。
     * 仓储按 {@code user_id} 过滤，只返回该用户自己的订单；返回字段为白名单，不含收货地址等隐私。
     */
    public List<OrderSummaryDTO> listByUser(Long userId, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 50));
        return orderRepository.listByUser(userId, safeLimit).stream()
                .map(order -> new OrderSummaryDTO(
                        order.getId(),
                        order.getProductId(),
                        order.getProductName(),
                        order.getProductPrice(),
                        order.getQuantity(),
                        order.getAmount(),
                        order.getOrderType(),
                        order.getStatus(),
                        order.getCreateTime(),
                        order.getPayTime()))
                .toList();
    }
}

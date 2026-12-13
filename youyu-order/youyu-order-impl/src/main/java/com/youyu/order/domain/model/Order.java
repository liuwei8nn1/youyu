package com.youyu.order.domain.model;

import com.youyu.common.exception.DomainException;
import com.youyu.common.i18n.I18N;
import com.youyu.order.api.constant.OrderI18nKey;
import com.youyu.order.domain.command.SeckillOrderCreateCmd;
import lombok.Getter;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 订单聚合根（领域层）
 * <p>
 * 职责：
 * 1. 封装订单的核心业务逻辑
 * 2. 保证订单数据的一致性
 * 3. 提供订单状态流转方法
 */
@Getter
public class Order implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 订单ID */
    @Getter
    private Long id;

    public void setId(Long id) {
        this.id = id;
    }

    public void setMerchantId(Long merchantId) {
        this.merchantId = merchantId;
    }

    /**
     * 所属商户ID
     * <p>订单归属于下单商品的商户
     */
    private Long merchantId;

    /** 订单号 */
    private String orderNo;

    /** 用户ID */
    private Long userId;

    /** 商品ID */
    private Long productId;

    /** 商品名称快照（商品改名/删除后仍可还原） */
    private String productName;

    /** 成交单价快照（普通=商品价，秒杀=秒杀价） */
    private BigDecimal productPrice;

    /** 购买数量 */
    private Integer quantity;

    /** 订单金额 */
    private BigDecimal amount;

    /** 订单类型：NORMAL-普通订单，SECKILL-秒杀订单 */
    private String orderType;

    /** 关联的秒杀活动ID（仅秒杀订单） */
    private Long activityId;

    /** 支付过期时间 */
    private LocalDateTime payExpireTime;

    /** 订单状态：0-待支付, 1-已支付, 2-已发货, 3-已完成, 4-已取消 */
    private Integer status;

    /** 支付渠道（当前仅 MOCK） */
    private String payChannel;

    /** 支付流水号（模拟支付生成） */
    private String payNo;

    /** 支付时间 */
    private LocalDateTime payTime;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 更新时间 */
    private LocalDateTime updateTime;

    /** 收货地址值对象（订单快照） */
    private ShippingAddress shippingAddress;

    // ==================== 常量定义 ====================

    /**
     * 订单类型：普通订单
     */
    public static final String ORDER_TYPE_NORMAL = "NORMAL";

    /**
     * 订单类型：秒杀订单
     */
    public static final String ORDER_TYPE_SECKILL = "SECKILL";

    /**
     * 订单状态：待支付
     */
    public static final int STATUS_PENDING = 0;

    /**
     * 订单状态：已支付
     */
    public static final int STATUS_PAID = 1;

    /**
     * 订单状态：已发货
     */
    public static final int STATUS_SHIPPED = 2;

    /**
     * 订单状态：已完成
     */
    public static final int STATUS_COMPLETED = 3;

    /**
     * 订单状态：已取消
     */
    public static final int STATUS_CANCELLED = 4;

    /**
     * 普通订单支付超时时间（分钟）
     */
    public static final int NORMAL_ORDER_PAY_TIMEOUT_MINUTES = 30;

    /**
     * 秒杀订单支付超时时间（分钟）
     */
    public static final int SECKILL_ORDER_PAY_TIMEOUT_MINUTES = 5;

    private Order() {
    }

    /**
     * 创建普通订单
     *
     * @param userId           用户ID
     * @param productId        商品ID
     * @param productName      商品名称（下单时快照）
     * @param merchantId       所属商户ID（从商品继承，顾客本身无商户归属）
     * @param quantity         购买数量
     * @param price            商品单价
     * @param shippingAddress  收货地址快照
     * @return 订单聚合根
     */
    public static Order createNormalOrder(Long userId, Long productId, String productName, Long merchantId,
                                                                       Integer quantity, BigDecimal price,
                                                                       ShippingAddress shippingAddress) {
        Order order = new Order();
        order.userId = userId;
        order.productId = productId;
        order.productName = productName;
        order.productPrice = price;
        order.merchantId = merchantId;
        order.quantity = quantity;
        order.amount = price.multiply(new BigDecimal(quantity));
        order.orderType = ORDER_TYPE_NORMAL;
        order.status = STATUS_PENDING;
        order.shippingAddress = shippingAddress;
        return order;
    }

    /**
     * 创建秒杀订单
     *
     * @param userId           用户ID
     * @param productId        商品ID
     * @param merchantId       所属商户ID（从商品继承，顾客本身无商户归属）
     * @param quantity         购买数量
     * @param amount           订单金额
     * @param activityId       秒杀活动ID
     * @param shippingAddress  收货地址快照
     * @return 订单聚合根
     */
    public static Order createSeckillOrder(SeckillOrderCreateCmd cmd) {
        Order order = new Order();
        order.userId = cmd.userId();
        order.productId = cmd.productId();
        order.productName = cmd.productName();
        order.productPrice = cmd.productPrice();
        order.merchantId = cmd.merchantId();
        order.quantity = cmd.quantity();
        order.amount = cmd.amount();
        order.orderType = ORDER_TYPE_SECKILL;
        order.activityId = cmd.activityId();
        order.status = STATUS_PENDING;
        order.shippingAddress = cmd.shippingAddress();
        return order;
    }

    /**
     * 从数据库恢复订单（用于查询）
     */
    public static Order restore(Long id, String orderNo, Long userId, Long productId, String productName,
                                                             BigDecimal productPrice, Long merchantId,
                                                             Integer quantity, BigDecimal amount, String orderType,
                                                             Long activityId, LocalDateTime payExpireTime,
                                                             Integer status, String payChannel, String payNo,
                                                             LocalDateTime payTime,
                                                             LocalDateTime createTime, LocalDateTime updateTime) {
        Order order = new Order();
        order.id = id;
        order.orderNo = orderNo;
        order.userId = userId;
        order.productId = productId;
        order.productName = productName;
        order.productPrice = productPrice;
        order.merchantId = merchantId;
        order.quantity = quantity;
        order.amount = amount;
        order.orderType = orderType;
        order.activityId = activityId;
        order.payExpireTime = payExpireTime;
        order.status = status;
        order.payChannel = payChannel;
        order.payNo = payNo;
        order.payTime = payTime;
        order.createTime = createTime;
        order.updateTime = updateTime;
        return order;
    }

    /**
     * 初始化订单（设置订单号、ID、时间等）
     *
     * @param orderId       订单ID
     * @param orderNo       订单号
     * @param payExpireTime 支付过期时间
     */
    public void initialize(Long orderId, String orderNo, LocalDateTime payExpireTime) {
        this.id = orderId;
        this.orderNo = orderNo;
        this.payExpireTime = payExpireTime;
        this.createTime = LocalDateTime.now();
        this.updateTime = LocalDateTime.now();
    }

    /**
     * 验证订单
     */
    public void validate() {
        if (userId == null || userId <= 0) {
            throw new IllegalArgumentException(I18N.msg(OrderI18nKey.ORDER_USER_ID_INVALID));
        }
        if (productId == null || productId <= 0) {
            throw new IllegalArgumentException(I18N.msg(OrderI18nKey.ORDER_PRODUCT_ID_INVALID));
        }
        if (quantity == null || quantity <= 0) {
            throw new IllegalArgumentException(I18N.msg(OrderI18nKey.ORDER_QUANTITY_POSITIVE));
        }
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException(I18N.msg(OrderI18nKey.ORDER_AMOUNT_POSITIVE));
        }
        if (orderType == null || (!ORDER_TYPE_NORMAL.equals(orderType) && !ORDER_TYPE_SECKILL.equals(orderType))) {
            throw new IllegalArgumentException(I18N.msg(OrderI18nKey.ORDER_TYPE_INVALID));
        }
        if (ORDER_TYPE_SECKILL.equals(orderType) && activityId == null) {
            throw new IllegalArgumentException(I18N.msg(OrderI18nKey.ORDER_SECKILL_ACTIVITY_REQUIRED));
        }
    }

    /**
     * 判断是否为秒杀订单
     */
    public boolean isSeckillOrder() {
        return ORDER_TYPE_SECKILL.equals(orderType);
    }

    /**
     * 获取支付超时时间（分钟）
     */
    public int getPayTimeoutMinutes() {
        if (ORDER_TYPE_SECKILL.equals(orderType)) {
            return SECKILL_ORDER_PAY_TIMEOUT_MINUTES;
        }
        return NORMAL_ORDER_PAY_TIMEOUT_MINUTES;
    }

    /**
     * 判断订单是否已过期
     */
    public boolean isExpired() {
        if (payExpireTime == null) {
            return false;
        }
        return LocalDateTime.now().isAfter(payExpireTime);
    }

    /**
     * 取消订单
     */
    public void cancel() {
        if (status != STATUS_PENDING) {
            throw new DomainException(I18N.msg(OrderI18nKey.ORDER_CANCEL_PENDING_ONLY));
        }
        this.status = STATUS_CANCELLED;
        this.updateTime = LocalDateTime.now();
    }

    /**
     * 标记订单为已支付（记录支付渠道、流水号与支付时间）
     */
    public void markAsPaid(String payChannel, String payNo, LocalDateTime payTime) {
        if (status != STATUS_PENDING) {
            throw new DomainException(I18N.msg(OrderI18nKey.ORDER_PAY_PENDING_ONLY));
        }
        this.status = STATUS_PAID;
        this.payChannel = payChannel;
        this.payNo = payNo;
        this.payTime = payTime;
        this.updateTime = LocalDateTime.now();
    }

    /**
     * 标记订单为超时
     */
    public void markAsTimeout() {
        if (status != STATUS_PENDING) {
            throw new DomainException(I18N.msg(OrderI18nKey.ORDER_TIMEOUT_PENDING_ONLY));
        }
        this.status = STATUS_CANCELLED;
        this.updateTime = LocalDateTime.now();
    }

    /**
     * 判断订单是否已支付
     */
    public boolean isPaid() {
        return status == STATUS_PAID;
    }

    /**
     * 是否仍待支付
     * <p>
     * 超时消息是下单时预发的延时消息，到达时订单可能已经支付/取消——这是正常现象，不是异常。
     */
    public boolean isPendingPay() {
        return status != null && status == STATUS_PENDING;
    }

    /**
     * 设置收货地址
     */
    public void setShippingAddress(ShippingAddress shippingAddress) {
        this.shippingAddress = shippingAddress;
    }
}
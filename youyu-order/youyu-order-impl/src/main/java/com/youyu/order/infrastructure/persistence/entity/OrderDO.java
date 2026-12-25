package com.youyu.order.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.youyu.framework.datasource.mybatis.LogicDeleteBaseDO;
import com.youyu.framework.datasource.mybatis.MerchantScoped;
import com.youyu.framework.datasource.mybatis.JsonbStringTypeHandler;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 订单数据对象
 * <p>订单归属于下单商品的商户
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "yy_order", autoResultMap = true)
public class OrderDO extends LogicDeleteBaseDO implements MerchantScoped {

    /** 所属商户ID */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long merchantId;

    @TableId(type = IdType.INPUT)
    private Long id;

    private String orderNo;
    private Long userId;
    private Long productId;

    /** 商品名称快照：商品改名/删除后，历史订单仍能还原「买了什么」 */
    private String productName;

    /** 成交单价快照：普通订单=商品价，秒杀订单=秒杀价 */
    private BigDecimal productPrice;

    private Integer quantity;
    private BigDecimal amount;

    /** 订单类型：NORMAL-普通订单，SECKILL-秒杀订单 */
    private String orderType;

    /** 关联的秒杀活动ID（仅秒杀订单） */
    private Long activityId;

    /** 支付截止时间 */
    private LocalDateTime payExpireTime;

    /** 订单状态：0-待支付, 1-已支付, 2-已发货, 3-已完成, 4-已取消 */
    private Integer status;

    /** 支付渠道（当前仅 MOCK） */
    private String payChannel;

    /** 支付流水号（模拟支付生成） */
    private String payNo;

    /** 支付时间 */
    private LocalDateTime payTime;

    /** 收货信息快照（JSONB，Java 侧用字符串承载） */
    @TableField(typeHandler = JsonbStringTypeHandler.class)
    private String receiverInfo;

    // ==================== 字段常量定义 ====================
    public static final String MERCHANT_ID = "merchant_id";
    public static final String ORDER_NO = "order_no";
    public static final String USER_ID = "user_id";
    public static final String PRODUCT_ID = "product_id";
    public static final String PRODUCT_NAME = "product_name";
    public static final String PRODUCT_PRICE = "product_price";
    public static final String QUANTITY = "quantity";
    public static final String AMOUNT = "amount";
    public static final String ORDER_TYPE = "order_type";
    public static final String ACTIVITY_ID = "activity_id";
    public static final String PAY_EXPIRE_TIME = "pay_expire_time";
    public static final String STATUS = "status";
    public static final String PAY_CHANNEL = "pay_channel";
    public static final String PAY_NO = "pay_no";
    public static final String PAY_TIME = "pay_time";
    public static final String CREATE_TIME = "create_time";
}

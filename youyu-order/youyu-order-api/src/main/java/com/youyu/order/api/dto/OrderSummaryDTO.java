package com.youyu.order.api.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 订单摘要（面向 AI 上下文，字段白名单）。
 * <p>
 * <b>数据边界</b>：
 * <ul>
 *   <li>这是用户本人视角的数据：调用方必须传入已从登录态解析的 {@code userId}，订单服务按 {@code user_id} 过滤；</li>
 *   <li>DTO 层面就不定义收货地址、收货人、电话、支付流水号等敏感字段，避免「定义了但忘了不填」；</li>
 *   <li>订单金额字段保持库内单位（元，{@code DECIMAL(10,2)}），不做分/元换算。</li>
 * </ul>
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class OrderSummaryDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 订单ID（用于引导用户回到订单详情页） */
    private Long orderId;

    /** 商品ID */
    private Long productId;

    /** 商品名称快照 */
    private String productName;

    /** 成交单价快照（元） */
    private BigDecimal productPrice;

    /** 购买数量 */
    private Integer quantity;

    /** 订单金额（元） */
    private BigDecimal amount;

    /** 订单类型：NORMAL / SECKILL */
    private String orderType;

    /** 订单状态：0-待支付, 1-已支付, 2-已发货, 3-已完成, 4-已取消 */
    private Integer status;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 支付时间（未支付为空） */
    private LocalDateTime payTime;
}

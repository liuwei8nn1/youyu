package com.youyu.order.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.math.BigDecimal;

/**
 * 秒杀订单创建请求
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "秒杀订单创建请求")
public class SeckillOrderCreateRequest implements Serializable {
    
    private static final long serialVersionUID = 1L;
    
    /** 用户ID */
    @Schema(description = "用户ID")
    private Long userId;
    
    /** 商品ID */
    @Schema(description = "商品ID")
    private Long productId;
    
    /** 购买数量 */
    @Schema(description = "购买数量")
    private Integer quantity;
    
    /** 订单金额 */
    @Schema(description = "订单金额")
    private BigDecimal amount;
    
    /** 秒杀活动ID */
    @Schema(description = "秒杀活动ID")
    private Long activityId;
}

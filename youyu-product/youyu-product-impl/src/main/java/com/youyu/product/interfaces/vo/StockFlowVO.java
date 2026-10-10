package com.youyu.product.interfaces.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 库存流水视图对象
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Data
public class StockFlowVO {

    private String id;

    /** 所属商户ID */
    private String merchantId;

    private String productId;
    private Long changeQuantity;
    private Long beforeStock;
    private Long afterStock;
    private String reason;
    private String operator;
    private LocalDateTime createTime;
}
package com.youyu.product.interfaces.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 价格历史视图对象
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Data
public class PriceHistoryVO {

    private String id;

    /** 所属商户ID */
    private String merchantId;

    private String productId;
    private BigDecimal oldPrice;
    private BigDecimal newPrice;
    private String reason;
    private String operator;
    private LocalDateTime createTime;
}
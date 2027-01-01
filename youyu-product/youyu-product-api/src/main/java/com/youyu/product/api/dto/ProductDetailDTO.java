package com.youyu.product.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;

/**
 * 商品详情DTO
 * <p>
 * 用于微服务间通过 HTTP/Feign 传递商品信息
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "商品详情DTO")
public class ProductDetailDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 商品ID */
    @Schema(description = "商品ID")
    private Long productId;

    /**
     * 所属商户ID
     * <p>
     * 一商品一商户。下单时 order-service 从这里继承商户归属，
     * 因为顾客本身不属于任何商户，不能从登录上下文拿。
     */
    @Schema(description = "所属商户ID（一商品一商户，继承归属）")
    private Long merchantId;

    /** 商品名称 */
    @Schema(description = "商品名称")
    private String productName;

    /** 商品描述 / 卖点 */
    @Schema(description = "商品描述")
    private String description;

    /** 商品价格 */
    @Schema(description = "商品价格")
    private BigDecimal price;

    /** 商品库存 */
    @Schema(description = "商品库存")
    private Long stock;

    /** 商品状态: 0-下架, 1-上架, -1-已删除 */
    @Schema(description = "状态")
    private Integer status;

    /** 是否为秒杀商品 */
    @Schema(description = "是否为秒杀商品")
    private Boolean seckill;
}
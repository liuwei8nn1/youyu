package com.youyu.product.interfaces.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;

/**
 * C 端商品列表项（公开数据）
 * <p>
 * 只暴露浏览所需的字段；ID 转 String 避免前端 JS 精度丢失。
 */
@Data
@Schema(description = "C 端商品列表项")
public class PublicProductVO {

    @Schema(description = "商品ID")
    private String id;

    @Schema(description = "商品名称")
    private String productName;

    @Schema(description = "商品描述")
    private String description;

    @Schema(description = "售价")
    private BigDecimal price;

    @Schema(description = "库存")
    private Long stock;
}

package com.youyu.product.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 商品分页查询条件（管理端入参）
 * <p>
 * 没有「商户ID」入参：可见范围由当前商户边界决定（商户员工本店、平台自营 {@code 0}）。
 * 总台要看某个商户的商品走独立入口 {@code /product/platformList}，商户号在那边显式传。
 */
@Data
@Schema(description = "商品分页查询条件")
public class ProductQueryRequest {

    /** 商品名称（模糊） */
    @Schema(description = "商品名称（模糊匹配）")
    private String productName;

    /** 商品状态：1-上架 0-下架 */
    @Schema(description = "商品状态（1-上架 0-下架）")
    private Integer status;
}

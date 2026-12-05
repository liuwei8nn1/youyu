package com.youyu.product.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 商品分页查询条件（管理端入参）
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

    /** 商户ID（仅平台身份生效；商户身份由登录上下文强制，忽略此参数） */
    @Schema(description = "商户ID（仅平台身份生效）")
    private Long merchantId;
}

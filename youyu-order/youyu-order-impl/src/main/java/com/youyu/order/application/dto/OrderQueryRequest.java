package com.youyu.order.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDateTime;

/**
 * 订单分页查询条件（管理端入参）
 */
@Data
@Schema(description = "订单分页查询条件")
public class OrderQueryRequest {

    /** 订单号（精确） */
    @Schema(description = "订单号（精确匹配）")
    private String orderNo;

    /** 订单状态：0-待支付 1-已支付 2-已发货 3-已完成 4-已取消 */
    @Schema(description = "订单状态")
    private Integer status;

    /** 订单类型：NORMAL-普通订单 SECKILL-秒杀订单 */
    @Schema(description = "订单类型（NORMAL/SECKILL）")
    private String orderType;

    /** 创建时间起（含） */
    @Schema(description = "创建时间起（含）")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private LocalDateTime startTime;

    /** 创建时间止（含） */
    @Schema(description = "创建时间止（含）")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private LocalDateTime endTime;

    /** 商户ID（仅平台身份生效；商户身份由登录上下文强制，忽略此参数） */
    @Schema(description = "商户ID（仅平台身份生效）")
    private Long merchantId;
}

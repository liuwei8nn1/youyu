package com.youyu.order.interfaces.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 支付结果视图对象
 * <p>
 * 支付成功与「模拟支付失败」都是业务结果，均返回 HTTP 200；
 * 订单不存在 / 非本人 / 已取消 / 已超时走异常。
 */
@Data
@Schema(description = "支付结果")
public class PayResultVO {

    @Schema(description = "是否支付成功")
    private Boolean success;
    @Schema(description = "订单ID")
    private String orderId;
    @Schema(description = "订单号")
    private String orderNo;
    @Schema(description = "订单状态（0-待支付 1-已支付）")
    private Integer status;
    @Schema(description = "支付渠道（MOCK）")
    private String payChannel;
    @Schema(description = "支付流水号（成功时返回）")
    private String payNo;
    @Schema(description = "支付时间（成功时返回）")
    private LocalDateTime payTime;
    @Schema(description = "失败原因（模拟失败时返回）")
    private String failureReason;
}

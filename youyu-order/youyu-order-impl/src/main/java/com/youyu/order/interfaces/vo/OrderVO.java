package com.youyu.order.interfaces.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
public class OrderVO {
    @Schema(description = "订单ID")
    private String id;
    @Schema(description = "订单号")
    private String orderNo;
    @Schema(description = "所属商户ID（0-平台）")
    private String merchantId;
    @Schema(description = "用户ID")
    private String userId;
    @Schema(description = "商品ID")
    private String productId;
    @Schema(description = "商品名称（下单时快照）")
    private String productName;
    @Schema(description = "成交单价（下单时快照）")
    private BigDecimal productPrice;
    @Schema(description = "购买数量")
    private Integer quantity;
    @Schema(description = "订单金额")
    private BigDecimal amount;
    @Schema(description = "订单类型（NORMAL-普通 / SECKILL-秒杀）")
    private String orderType;
    @Schema(description = "秒杀活动ID")
    private String activityId;

    @Schema(description = "收货人姓名")
    private String receiverName;
    @Schema(description = "收货人电话")
    private String receiverPhone;
    @Schema(description = "省份")
    private String province;
    @Schema(description = "城市")
    private String city;
    @Schema(description = "区/县")
    private String district;
    @Schema(description = "详细地址")
    private String detailAddress;
    @Schema(description = "邮政编码")
    private String zipCode;

    @Schema(description = "支付截止时间")
    private LocalDateTime payExpireTime;
    @Schema(description = "支付渠道（MOCK）")
    private String payChannel;
    @Schema(description = "支付流水号")
    private String payNo;
    @Schema(description = "支付时间")
    private LocalDateTime payTime;
    @Schema(description = "订单状态")
    private Integer status;
    @Schema(description = "创建时间")
    private LocalDateTime createTime;
    @Schema(description = "更新时间")
    private LocalDateTime updateTime;
}
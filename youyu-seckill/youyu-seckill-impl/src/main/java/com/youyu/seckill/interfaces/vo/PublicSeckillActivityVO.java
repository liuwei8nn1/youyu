package com.youyu.seckill.interfaces.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * C 端秒杀活动列表项（公开数据）
 */
@Data
@Schema(description = "C 端秒杀活动列表项")
public class PublicSeckillActivityVO {

    @Schema(description = "活动ID")
    private String id;

    @Schema(description = "商品ID")
    private String productId;

    @Schema(description = "秒杀开始时间")
    private LocalDateTime startTime;

    @Schema(description = "秒杀结束时间")
    private LocalDateTime endTime;

    @Schema(description = "秒杀库存")
    private Integer stock;

    @Schema(description = "剩余库存（Redis 实时值，未预热时为 0）")
    private Long remainingStock;

    @Schema(description = "每人限购数量")
    private Integer limitPerUser;

    @Schema(description = "秒杀价格")
    private BigDecimal seckillPrice;
}

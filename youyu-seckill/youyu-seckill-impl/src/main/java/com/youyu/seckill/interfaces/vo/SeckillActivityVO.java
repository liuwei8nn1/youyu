package com.youyu.seckill.interfaces.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 秒杀活动视图对象
 */
@Data
public class SeckillActivityVO {
    @Schema(description = "活动ID")
    private String id;
    @Schema(description = "所属商户ID（0-平台）")
    private String merchantId;
    @Schema(description = "商品ID")
    private String productId;
    @Schema(description = "秒杀开始时间")
    private LocalDateTime startTime;
    @Schema(description = "秒杀结束时间")
    private LocalDateTime endTime;
    @Schema(description = "秒杀库存")
    private Integer stock;
    @Schema(description = "Redis 剩余库存（预热后的实时值，活动未预热时为 0）")
    private Long remainingStock;
    @Schema(description = "每人限购数量")
    private Integer limitPerUser;
    @Schema(description = "秒杀价格")
    private BigDecimal seckillPrice;
    @Schema(description = "创建时间")
    private LocalDateTime createTime;
    @Schema(description = "更新时间")
    private LocalDateTime updateTime;
    @Schema(description = "乐观锁版本号（编辑时回传）")
    private Integer version;
}

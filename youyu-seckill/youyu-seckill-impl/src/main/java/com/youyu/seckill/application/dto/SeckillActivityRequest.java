package com.youyu.seckill.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 秒杀活动请求（创建/更新）
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Data
@CheckForm(label = "秒杀活动")
@Schema(description = "秒杀活动请求（创建/更新）")
public class SeckillActivityRequest implements Form {

    @Schema(description = "活动ID（更新时必填）")
    private Long id;
    @Schema(description = "商品ID")
    private Long productId;
    @Schema(description = "秒杀开始时间")
    private LocalDateTime startTime;
    @Schema(description = "秒杀结束时间")
    private LocalDateTime endTime;
    @Schema(description = "秒杀库存")
    private Integer stock;
    @Schema(description = "每人限购数量")
    private Integer limitPerUser;
    @Schema(description = "秒杀价格")
    private BigDecimal seckillPrice;

    @Override
    public void validate() {
        I18N.assertTrue(productId != null && productId > 0, "商品ID无效");
        I18N.assertTrue(seckillPrice != null && seckillPrice.compareTo(BigDecimal.ZERO) > 0, "秒杀价格必须大于0");
        I18N.assertTrue(stock != null && stock > 0, "秒杀库存必须大于0");
        I18N.assertTrue(startTime != null, "开始时间不能为空");
        I18N.assertTrue(endTime != null, "结束时间不能为空");
        I18N.assertTrue(endTime != null && endTime.isAfter(startTime), "结束时间必须晚于开始时间");
    }
}
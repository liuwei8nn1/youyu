package com.youyu.seckill.application.dto;

import com.youyu.common.i18n.I18N;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.seckill.api.constant.SeckillI18nKey;
import io.swagger.v3.oas.annotations.media.Schema;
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

    /** 活动ID（更新时必填，创建时不传） */
    @Schema(description = "活动ID（更新时必填）")
    private Long id;

    /** 商品ID */
    @Schema(description = "商品ID")
    private Long productId;

    /** 秒杀开始时间 */
    @Schema(description = "秒杀开始时间")
    private LocalDateTime startTime;

    /** 秒杀结束时间 */
    @Schema(description = "秒杀结束时间")
    private LocalDateTime endTime;

    /** 秒杀库存 */
    @Schema(description = "秒杀库存")
    private Integer stock;

    /** 每人限购数量（不传默认 1） */
    @Schema(description = "每人限购数量")
    private Integer limitPerUser;

    /** 秒杀价格 */
    @Schema(description = "秒杀价格")
    private BigDecimal seckillPrice;

    /** 乐观锁版本号（更新时回传，创建不传） */
    @Schema(description = "乐观锁版本号（编辑回显时带回，可不传）")
    private Integer version;

    @Override
    public void validate() {
        AssertParam.assertTrue(productId != null && productId > 0, I18N.msg(SeckillI18nKey.SECKILL_PRODUCT_ID_INVALID));
        AssertParam.assertTrue(seckillPrice != null && seckillPrice.compareTo(BigDecimal.ZERO) > 0,
                I18N.msg(SeckillI18nKey.SECKILL_PRICE_POSITIVE));
        AssertParam.assertTrue(stock != null && stock > 0, I18N.msg(SeckillI18nKey.SECKILL_STOCK_POSITIVE));
        AssertParam.assertTrue(startTime != null, I18N.msg(SeckillI18nKey.SECKILL_START_TIME_REQUIRED));
        AssertParam.assertTrue(endTime != null, I18N.msg(SeckillI18nKey.SECKILL_END_TIME_REQUIRED));
        AssertParam.assertTrue(endTime != null && endTime.isAfter(startTime), I18N.msg(SeckillI18nKey.SECKILL_TIME_ORDER_INVALID));
    }
}

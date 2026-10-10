package com.youyu.seckill.application.dto;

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
public class SeckillActivityRequest implements Form {

    private Long id;
    private Long productId;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private Integer stock;
    private Integer limitPerUser;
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
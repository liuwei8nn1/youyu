package com.youyu.seckill.application.dto;

import com.youyu.common.i18n.I18N;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.seckill.api.constant.SeckillI18nKey;
import lombok.Data;

/** 秒杀下单请求，所选地址在占用配额前校验并固定快照。 */
@Data
@CheckForm(label = "秒杀订单")
public class SeckillOrderRequest implements Form {

    /** 商品ID */
    private Long productId;
    /** 购买数量 */
    private Integer quantity;
    /** 本次选定的收货地址ID */
    private Long addressId;

    @Override
    public void validate() {
        AssertParam.assertTrue(productId != null && productId > 0, I18N.msg(SeckillI18nKey.SECKILL_PRODUCT_ID_INVALID));
        AssertParam.assertTrue(quantity != null && quantity > 0, I18N.msg(SeckillI18nKey.SECKILL_QUANTITY_POSITIVE));
        AssertParam.assertTrue(addressId != null && addressId > 0, I18N.msg(SeckillI18nKey.SECKILL_ADDRESS_REQUIRED));
    }
}

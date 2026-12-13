package com.youyu.order.application.dto;

import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.order.api.constant.OrderI18nKey;
import lombok.Data;

/** 普通下单请求，地址必须是当前用户拥有的地址。 */
@Data
@CheckForm(label = "订单")
public class CreateOrderRequest implements Form {

    /** 商品ID */
    private Long productId;
    /** 购买数量 */
    private Integer quantity;
    /** 选定的收货地址ID */
    private Long addressId;

    @Override
    public void validate() {
        I18N.assertTrue(productId != null && productId > 0, I18N.msg(OrderI18nKey.ORDER_PRODUCT_ID_INVALID));
        I18N.assertTrue(quantity != null && quantity > 0, I18N.msg(OrderI18nKey.ORDER_QUANTITY_POSITIVE));
        I18N.assertTrue(addressId != null && addressId > 0, I18N.msg(OrderI18nKey.ORDER_ADDRESS_REQUIRED));
    }
}

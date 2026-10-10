package com.youyu.order.application.dto;

import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

/**
 * 创建订单请求
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Data
@CheckForm(label = "创建订单")
public class CreateOrderRequest implements Form {

    private Long productId;
    private Integer quantity;

    @Override
    public void validate() {
        I18N.assertTrue(productId != null && productId > 0, "商品ID无效");
        I18N.assertTrue(quantity != null && quantity > 0, "购买数量必须大于0");
    }
}
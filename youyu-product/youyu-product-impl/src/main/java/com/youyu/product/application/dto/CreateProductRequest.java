package com.youyu.product.application.dto;

import com.youyu.common.i18n.AssertParam;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.product.api.constant.ProductI18nKey;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 创建商品请求
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Data
@CheckForm
public class CreateProductRequest implements Form {

    private String productName;
    private String description;
    private BigDecimal price;
    private Long stock;

    @Override
    public void validate() {
        AssertParam.assertTrue(productName != null && !productName.isBlank(), ProductI18nKey.PRODUCT_NAME_REQUIRED);
        AssertParam.assertTrue(price != null && price.compareTo(BigDecimal.ZERO) > 0, ProductI18nKey.PRODUCT_PRICE_POSITIVE);
        AssertParam.assertTrue(stock != null && stock >= 0, ProductI18nKey.PRODUCT_STOCK_NON_NEGATIVE);
    }
}
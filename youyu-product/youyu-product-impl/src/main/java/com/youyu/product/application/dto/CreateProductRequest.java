package com.youyu.product.application.dto;

import com.youyu.common.i18n.I18N;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 创建商品请求
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Data
@CheckForm(label = "创建商品")
public class CreateProductRequest implements Form {

    private String productName;
    private String description;
    private BigDecimal price;
    private Long stock;

    @Override
    public void validate() {
        AssertParam.assertTrue(productName != null && !productName.isBlank(), "商品名称不能为空");
        AssertParam.assertTrue(price != null && price.compareTo(BigDecimal.ZERO) > 0, "商品价格必须大于0");
        AssertParam.assertTrue(stock != null && stock >= 0, "库存不能为负数");
    }
}
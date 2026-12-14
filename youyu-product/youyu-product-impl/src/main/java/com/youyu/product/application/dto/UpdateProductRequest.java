package com.youyu.product.application.dto;

import com.youyu.common.i18n.I18N;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 更新商品请求
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Data
@CheckForm(label = "更新商品")
public class UpdateProductRequest implements Form {

    private Long productId;
    private String productName;
    private String description;
    private BigDecimal price;

    @Override
    public void validate() {
        AssertParam.assertTrue(productId != null, "商品ID不能为空");
        if (price != null) {
            AssertParam.assertTrue(price.compareTo(BigDecimal.ZERO) > 0, "商品价格必须大于0");
        }
    }
}
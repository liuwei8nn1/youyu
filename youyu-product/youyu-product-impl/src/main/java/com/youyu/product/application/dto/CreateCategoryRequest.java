package com.youyu.product.application.dto;

import com.youyu.common.i18n.I18N;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

/**
 * 创建商品分类请求
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Data
@CheckForm(label = "创建商品分类")
public class CreateCategoryRequest implements Form {

    private String categoryName;
    private Long parentId;
    private Integer level;
    private Integer sortOrder;

    @Override
    public void validate() {
        AssertParam.assertTrue(categoryName != null && !categoryName.isBlank(), "分类名称不能为空");
    }
}
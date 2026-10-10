package com.youyu.product.interfaces.converter;

import com.youyu.product.domain.model.Category;
import com.youyu.product.interfaces.vo.CategoryVO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

import java.util.List;

/**
 * 商品分类视图转换器
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Mapper
public interface CategoryConverter {

    CategoryConverter INSTANCE = Mappers.getMapper(CategoryConverter.class);

    @Mapping(target = "children", ignore = true)
    CategoryVO toVO(Category category);

    List<CategoryVO> toVOList(List<Category> categories);
}
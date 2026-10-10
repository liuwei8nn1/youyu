package com.youyu.product.interfaces.converter;

import com.youyu.product.domain.model.Product;
import com.youyu.product.interfaces.vo.ProductVO;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * 商品视图转换器
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Mapper
public interface ProductConverter {

    ProductConverter INSTANCE = Mappers.getMapper(ProductConverter.class);

    ProductVO toVO(Product product);
}
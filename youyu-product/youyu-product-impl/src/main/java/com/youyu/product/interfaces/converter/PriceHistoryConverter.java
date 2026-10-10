package com.youyu.product.interfaces.converter;

import com.youyu.product.domain.model.PriceHistory;
import com.youyu.product.interfaces.vo.PriceHistoryVO;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

import java.util.List;

/**
 * 价格历史视图转换器
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Mapper
public interface PriceHistoryConverter {

    PriceHistoryConverter INSTANCE = Mappers.getMapper(PriceHistoryConverter.class);

    PriceHistoryVO toVO(PriceHistory priceHistory);

    List<PriceHistoryVO> toVOList(List<PriceHistory> priceHistories);
}
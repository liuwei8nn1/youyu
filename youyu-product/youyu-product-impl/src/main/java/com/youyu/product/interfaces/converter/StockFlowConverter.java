package com.youyu.product.interfaces.converter;

import com.youyu.product.domain.model.StockFlow;
import com.youyu.product.interfaces.vo.StockFlowVO;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

import java.util.List;

/**
 * 库存流水视图转换器
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Mapper
public interface StockFlowConverter {

    StockFlowConverter INSTANCE = Mappers.getMapper(StockFlowConverter.class);

    StockFlowVO toVO(StockFlow stockFlow);

    List<StockFlowVO> toVOList(List<StockFlow> stockFlows);
}
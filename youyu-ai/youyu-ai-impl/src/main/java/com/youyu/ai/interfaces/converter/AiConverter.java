package com.youyu.ai.interfaces.converter;

import com.youyu.ai.api.dto.AiPolishResponse;
import com.youyu.ai.api.dto.AiGenerateResponse;
import com.youyu.ai.interfaces.vo.AiPolishVO;
import com.youyu.ai.interfaces.vo.AiGenerateVO;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * AI 视图转换器
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Mapper
public interface AiConverter {

    AiConverter INSTANCE = Mappers.getMapper(AiConverter.class);

    AiPolishVO toPolishVO(AiPolishResponse response);

    AiGenerateVO toGenerateVO(AiGenerateResponse response);
}
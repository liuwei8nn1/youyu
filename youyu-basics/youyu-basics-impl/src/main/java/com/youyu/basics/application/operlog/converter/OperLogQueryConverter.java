package com.youyu.basics.application.operlog.converter;

import com.youyu.basics.application.operlog.dto.OperLogPageQuery;
import com.youyu.basics.domain.operlog.query.OperLogQuery;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * 操作日志查询入参 → 领域查询对象转换器
 */
@Mapper
public interface OperLogQueryConverter {

    OperLogQueryConverter INSTANCE = Mappers.getMapper(OperLogQueryConverter.class);

    OperLogQuery toQuery(OperLogPageQuery request);
}

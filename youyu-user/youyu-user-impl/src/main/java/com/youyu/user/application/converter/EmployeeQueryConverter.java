package com.youyu.user.application.converter;

import com.youyu.user.application.dto.EmployeeQueryRequest;
import com.youyu.user.domain.query.EmployeeQuery;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * 员工查询入参 → 领域查询对象转换器。
 */
@Mapper
public interface EmployeeQueryConverter {

    EmployeeQueryConverter INSTANCE = Mappers.getMapper(EmployeeQueryConverter.class);

    EmployeeQuery toQuery(EmployeeQueryRequest request);
}

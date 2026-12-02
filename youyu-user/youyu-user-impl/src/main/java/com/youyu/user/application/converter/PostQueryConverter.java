package com.youyu.user.application.converter;

import com.youyu.user.application.dto.PostQueryRequest;
import com.youyu.user.domain.query.PostQuery;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * 岗位查询入参 → 领域查询对象转换器。
 */
@Mapper
public interface PostQueryConverter {

    PostQueryConverter INSTANCE = Mappers.getMapper(PostQueryConverter.class);

    PostQuery toQuery(PostQueryRequest request);
}

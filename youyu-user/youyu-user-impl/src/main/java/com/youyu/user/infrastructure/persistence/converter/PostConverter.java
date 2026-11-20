package com.youyu.user.infrastructure.persistence.converter;

import com.youyu.user.domain.model.Post;
import com.youyu.user.infrastructure.persistence.entity.PostDO;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * 岗位转换器
 */
@Mapper
public interface PostConverter {
    PostConverter INSTANCE = Mappers.getMapper(PostConverter.class);

    /**
     * DO转领域模型
     */
    Post toDomain(PostDO postDO);

    /**
     * 领域模型转DO
     */
    PostDO toDO(Post post);
}

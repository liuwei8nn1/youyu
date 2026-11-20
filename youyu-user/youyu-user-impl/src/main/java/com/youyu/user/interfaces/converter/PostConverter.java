package com.youyu.user.interfaces.converter;

import com.youyu.user.domain.model.Post;
import com.youyu.user.interfaces.vo.PostVO;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

import java.util.List;

/**
 * 岗位VO转换器
 */
@Mapper
public interface PostConverter {

    PostConverter INSTANCE = Mappers.getMapper(PostConverter.class);

    PostVO toVO(Post post);

    List<PostVO> toVOList(List<Post> posts);
}

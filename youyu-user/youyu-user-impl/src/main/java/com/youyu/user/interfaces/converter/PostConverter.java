package com.youyu.user.interfaces.converter;

import com.youyu.user.domain.model.Post;
import com.youyu.user.interfaces.vo.PostVO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

import java.util.List;

/**
 * 岗位VO转换器
 * <p>
 * {@code merchantName} 来自商户表，领域模型里没有这个字段，
 * 由 {@code PostApplicationService} 按需回填，这里显式忽略。
 */
@Mapper
public interface PostConverter {

    PostConverter INSTANCE = Mappers.getMapper(PostConverter.class);

    @Mapping(target = "merchantName", ignore = true)
    PostVO toVO(Post post);

    List<PostVO> toVOList(List<Post> posts);
}

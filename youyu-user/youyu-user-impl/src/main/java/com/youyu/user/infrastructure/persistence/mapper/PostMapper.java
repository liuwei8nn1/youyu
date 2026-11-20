package com.youyu.user.infrastructure.persistence.mapper;

import com.youyu.framework.datasource.mybatis.BaseDao;
import com.youyu.user.infrastructure.persistence.entity.PostDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * 岗位Mapper
 */
@Mapper
public interface PostMapper extends BaseDao<PostDO> {
}

package com.youyu.auth.infrastructure.persistence.mapper;

import com.youyu.auth.infrastructure.persistence.entity.PasswordHistoryDO;
import com.youyu.framework.datasource.mybatis.BaseDao;
import org.apache.ibatis.annotations.Mapper;

/**
 * 密码历史 Mapper
 */
@Mapper
public interface PasswordHistoryMapper extends BaseDao<PasswordHistoryDO> {
}

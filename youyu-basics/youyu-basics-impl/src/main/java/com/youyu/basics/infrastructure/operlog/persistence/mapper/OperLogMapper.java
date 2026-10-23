package com.youyu.basics.infrastructure.operlog.persistence.mapper;

import com.youyu.basics.infrastructure.operlog.persistence.entity.OperLogDO;
import com.youyu.framework.datasource.mybatis.BaseDao;
import org.apache.ibatis.annotations.Mapper;

/**
 * 操作日志 Mapper
 */
@Mapper
public interface OperLogMapper extends BaseDao<OperLogDO> {
}
package com.youyu.basics.infrastructure.meta.persistence.mapper;

import com.youyu.basics.infrastructure.meta.persistence.entity.MetaDO;
import com.youyu.framework.datasource.mybatis.BaseDao;
import org.apache.ibatis.annotations.Mapper;

/**
 * meta 配置 Mapper。
 * <p>
 * 查询条件全部由仓储层的 {@code SmartQueryWrapper} 构造，无需自定义 SQL。
 */
@Mapper
public interface MetaMapper extends BaseDao<MetaDO> {
}

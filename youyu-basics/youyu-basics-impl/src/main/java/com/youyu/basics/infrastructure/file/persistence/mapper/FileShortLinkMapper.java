package com.youyu.basics.infrastructure.file.persistence.mapper;

import com.youyu.basics.infrastructure.file.persistence.entity.FileShortLinkDO;
import com.youyu.framework.datasource.mybatis.BaseDao;
import org.apache.ibatis.annotations.Mapper;

/**
 * 文件短链 Mapper。
 * <p>
 * 无自定义 SQL：查询按 {@code code}、撤销走逻辑删除、计数走 update，MyBatis-Plus 足够。
 */
@Mapper
public interface FileShortLinkMapper extends BaseDao<FileShortLinkDO> {
}

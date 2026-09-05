package com.youyu.basics.infrastructure.file.mapper;

import com.youyu.basics.infrastructure.file.entity.DownloadRecordDO;
import com.youyu.framework.datasource.mybatis.BaseDao;
import org.apache.ibatis.annotations.Mapper;

/**
 * 下载中心记录 Mapper
 */
@Mapper
public interface DownloadRecordMapper extends BaseDao<DownloadRecordDO> {
}
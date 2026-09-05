package com.youyu.basics.infrastructure.file.repository;

import com.youyu.basics.domain.file.query.DownloadRecordQuery;
import com.youyu.basics.domain.file.repository.DownloadRecordRepository;
import com.youyu.basics.infrastructure.file.entity.DownloadRecordDO;
import com.youyu.basics.infrastructure.file.mapper.DownloadRecordMapper;
import com.youyu.framework.datasource.mybatis.*;
import org.springframework.stereotype.Repository;

/**
 * 下载中心记录仓储实现
 */
@Repository
public class DownloadRecordRepositoryImpl
        extends BaseRepositoryImpl<DownloadRecordDO,DownloadRecordMapper,Long>
        implements DownloadRecordRepository {

    @Override
    public boolean updateById(DownloadRecordDO record) {
        return this.update(record) > 0;
    }

    @Override
    public DownloadRecordDO findById(String id) {
        return this.get(Long.parseLong(id));
    }

    @Override
    public Page<DownloadRecordDO> pageQuery(DownloadRecordQuery query) {
        return this.selectPage(query.getPage(), new SmartQueryWrapper<DownloadRecordDO>()
                .eq(DownloadRecordDO.USER_ID, query.getUserId())
                .eq(DownloadRecordDO.TYPE, query.getType())
                .eq(DownloadRecordDO.SUB_TYPE, query.getSubType())
                .orderByDesc(DownloadRecordDO.ID));
    }

}
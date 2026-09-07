package com.youyu.basics.infrastructure.file.persistence.repository;

import com.youyu.basics.domain.file.model.DownloadRecord;
import com.youyu.basics.domain.file.query.DownloadRecordQuery;
import com.youyu.basics.domain.file.repository.DownloadRecordRepository;
import com.youyu.basics.infrastructure.file.persistence.converter.DownloadRecordDOConverter;
import com.youyu.basics.infrastructure.file.persistence.entity.DownloadRecordDO;
import com.youyu.basics.infrastructure.file.persistence.mapper.DownloadRecordMapper;
import com.youyu.framework.datasource.mybatis.BaseRepositoryImpl;
import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import org.springframework.stereotype.Repository;

/**
 * 下载中心记录仓储实现：DO ↔ 领域模型互转隔离在 persistence 层。
 */
@Repository
public class DownloadRecordRepositoryImpl
        extends BaseRepositoryImpl<DownloadRecordDO, DownloadRecordMapper, Long>
        implements DownloadRecordRepository {

    @Override
    public void save(DownloadRecord record) {
        DownloadRecordDO recordDO = DownloadRecordDOConverter.INSTANCE.toDO(record);
        this.save(recordDO);
        record.setId(recordDO.getId());
    }

    @Override
    public boolean updateById(DownloadRecord record) {
        return this.update(DownloadRecordDOConverter.INSTANCE.toDO(record)) > 0;
    }

    @Override
    public DownloadRecord findById(String id) {
        DownloadRecordDO recordDO = this.get(Long.parseLong(id));
        return DownloadRecordDOConverter.INSTANCE.toModel(recordDO);
    }

    @Override
    public Page<DownloadRecord> pageQuery(Page<?> page, DownloadRecordQuery query) {
        Page<DownloadRecordDO> listPage = this.selectPage(page, new SmartQueryWrapper<DownloadRecordDO>()
                .eq(DownloadRecordDO.USER_ID, query.getUserId())
                .eq(DownloadRecordDO.TYPE, query.getType())
                .eq(DownloadRecordDO.SUB_TYPE, query.getSubType())
                .orderByDesc(DownloadRecordDO.ID));
        return listPage.transform(DownloadRecordDOConverter.INSTANCE::toModel);
    }
}

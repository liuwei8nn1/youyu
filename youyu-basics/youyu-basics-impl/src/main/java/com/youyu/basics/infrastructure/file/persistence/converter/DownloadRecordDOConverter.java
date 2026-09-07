package com.youyu.basics.infrastructure.file.persistence.converter;

import com.youyu.basics.domain.file.model.DownloadRecord;
import com.youyu.basics.infrastructure.file.persistence.entity.DownloadRecordDO;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * 下载记录 持久化对象 ↔ 领域模型 转换器（仅 persistence 层使用）。
 */
@Mapper
public interface DownloadRecordDOConverter {

    DownloadRecordDOConverter INSTANCE = Mappers.getMapper(DownloadRecordDOConverter.class);

    /**
     * DO → 领域模型（经 {@code restore} 重建，保持模型不变量）。
     */
    default DownloadRecord toModel(DownloadRecordDO recordDO) {
        if (recordDO == null) {
            return null;
        }
        return DownloadRecord.restore(recordDO.getId(), recordDO.getUserId(), recordDO.getFilename(),
                recordDO.getStatus(), recordDO.getSize(), recordDO.getFailReason(), recordDO.getType(),
                recordDO.getSubType(), recordDO.getRemark(), recordDO.getFileId(), recordDO.getFinishTime(),
                recordDO.getCreateTime());
    }

    /**
     * 领域模型 → DO（MapStruct 按同名字段自动映射）。
     */
    DownloadRecordDO toDO(DownloadRecord record);
}

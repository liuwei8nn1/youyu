package com.youyu.basics.application.file.converter;

import com.youyu.basics.application.file.dto.DownloadRecordPageQuery;
import com.youyu.basics.domain.file.query.DownloadRecordQuery;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * 下载记录查询入参 → 领域查询对象转换器
 */
@Mapper
public interface DownloadRecordQueryConverter {

    DownloadRecordQueryConverter INSTANCE = Mappers.getMapper(DownloadRecordQueryConverter.class);

    DownloadRecordQuery toQuery(DownloadRecordPageQuery request);
}

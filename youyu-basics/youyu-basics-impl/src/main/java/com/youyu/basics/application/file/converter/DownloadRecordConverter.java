package com.youyu.basics.application.file.converter;

import com.youyu.basics.api.file.dto.DownloadRecordVO;
import com.youyu.basics.domain.file.model.DownloadRecord;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * 下载记录转换器：领域模型 → VO。
 * <p>
 * 记录的创建走 {@code DownloadRecord.create(...)} 领域工厂，无需请求→模型转换；
 * DO ↔ 模型互转由 persistence 层 converter 负责。
 */
@Mapper
public interface DownloadRecordConverter {

    DownloadRecordConverter INSTANCE = Mappers.getMapper(DownloadRecordConverter.class);

    /**
     * 记录模型 → VO（id 自动 Long → String，createTime 同名自动映射）。
     */
    DownloadRecordVO toVO(DownloadRecord record);
}

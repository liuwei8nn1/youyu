package com.youyu.basics.application.file.converter;

import com.youyu.basics.api.file.dto.DownloadRecordVO;
import com.youyu.basics.domain.file.model.DownloadRecord;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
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
     * 记录模型 → VO（id 自动 Long → String）。
     * <p>
     * createdAt → createTime 为不同名映射，必须显式声明，否则 createTime 丢失。
     */
    @Mapping(source = "createdAt", target = "createTime")
    DownloadRecordVO toVO(DownloadRecord record);
}

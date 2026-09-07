package com.youyu.basics.infrastructure.file.persistence.converter;

import com.youyu.basics.domain.file.model.File;
import com.youyu.basics.infrastructure.file.persistence.entity.FileDO;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * 文件 持久化对象 ↔ 领域模型 转换器（仅 persistence 层使用）。
 */
@Mapper
public interface FileDOConverter {

    FileDOConverter INSTANCE = Mappers.getMapper(FileDOConverter.class);

    /**
     * DO → 领域模型（经 {@code restore} 重建，保持模型不变量）。
     */
    default File toModel(FileDO fileDO) {
        if (fileDO == null) {
            return null;
        }
        return File.restore(fileDO.getFileId(), fileDO.getFileName(), fileDO.getFileSize(),
                fileDO.getContentType(), fileDO.getStoragePath(), fileDO.getAccessUrl());
    }

    /**
     * 领域模型 → DO（MapStruct 按同名字段自动映射）。
     */
    FileDO toDO(File file);
}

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
     * <p>
     * 主键 {@code id} 即业务侧 fileId。
     */
    default File toModel(FileDO fileDO) {
        if (fileDO == null) {
            return null;
        }
        return File.restore(fileDO.getId(), fileDO.getFileName(), fileDO.getFileSize(),
                fileDO.getContentType(), fileDO.getStoragePath(), fileDO.getOwnerUserId(),
                fileDO.getMerchantId(), fileDO.getBusinessType(), fileDO.getStoreType(),
                fileDO.getState(), fileDO.getExpireAt());
    }

    /**
     * 领域模型 → DO。
     * <p>
     * 手写映射而非同名自动映射：领域模型叫 {@code fileId}，DO 里是主键 {@code id}，
     * 名字不同，让 MapStruct 自动映射会漏字段。
     */
    default FileDO toDO(File file) {
        if (file == null) {
            return null;
        }
        FileDO fileDO = new FileDO();
        fileDO.setId(file.getFileId());
        fileDO.setFileName(file.getFileName());
        fileDO.setFileSize(file.getFileSize());
        fileDO.setContentType(file.getContentType());
        fileDO.setStoragePath(file.getStoragePath());
        fileDO.setOwnerUserId(file.getOwnerUserId());
        fileDO.setMerchantId(file.getMerchantId());
        fileDO.setBusinessType(file.getBusinessType());
        fileDO.setStoreType(file.getStoreType());
        fileDO.setState(file.getState());
        fileDO.setExpireAt(file.getExpireAt());
        return fileDO;
    }
}

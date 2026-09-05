package com.youyu.basics.application.file.converter;

import com.youyu.basics.api.file.dto.FileUploadRequest;
import com.youyu.basics.api.file.dto.FileUploadResponse;
import com.youyu.basics.domain.file.gateway.FileStorageGateway;
import com.youyu.basics.infrastructure.file.entity.FileDO;
import org.mapstruct.BeanMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

/**
 * 文件转换器：上传请求/存储结果 ↔ 文件实体 ↔ 响应。
 * <p>
 * 组装规则内聚在转换器，应用服务不再逐字段 set。
 */
@Mapper
public interface FileConverter {

    FileConverter INSTANCE = Mappers.getMapper(FileConverter.class);

    /**
     * 上传请求 + 存储结果 → 文件实体。
     * <p>
     * 主键/审计字段由框架与数据库负责，不映射。
     */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(source = "fileId", target = "fileId")
    @Mapping(source = "request.fileName", target = "fileName")
    @Mapping(source = "request.contentType", target = "contentType")
    @Mapping(source = "contentSize", target = "fileSize")
    @Mapping(source = "stored.storagePath", target = "storagePath")
    @Mapping(source = "stored.accessUrl", target = "accessUrl")
    FileDO toDO(String fileId, FileUploadRequest request, long contentSize,
                FileStorageGateway.StoredFile stored);

    /**
     * 文件实体 → 上传响应（fileUrl 取自 accessUrl）。
     */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(source = "fileId", target = "fileId")
    @Mapping(source = "accessUrl", target = "fileUrl")
    @Mapping(source = "fileName", target = "fileName")
    @Mapping(source = "fileSize", target = "fileSize")
    FileUploadResponse toResponse(FileDO file);
}

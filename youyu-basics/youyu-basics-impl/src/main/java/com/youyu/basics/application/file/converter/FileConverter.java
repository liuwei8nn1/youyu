package com.youyu.basics.application.file.converter;

import com.youyu.basics.api.file.dto.FileUploadResponse;
import com.youyu.basics.domain.file.model.File;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

/**
 * 文件转换器：领域模型 → 上传响应。
 * <p>
 * 文件的创建走 {@code File.create(...)} 领域工厂；DO ↔ 模型互转由 persistence 层 converter 负责。
 */
@Mapper
public interface FileConverter {

    FileConverter INSTANCE = Mappers.getMapper(FileConverter.class);

    /**
     * 文件模型 → 上传响应（fileUrl 取自 accessUrl，不同名映射必须显式声明）。
     */
    @Mapping(source = "accessUrl", target = "fileUrl")
    FileUploadResponse toResponse(File file);
}

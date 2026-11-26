package com.youyu.basics.application.file.converter;

import com.youyu.basics.api.file.dto.FileUploadResponse;
import com.youyu.basics.domain.file.model.File;

/**
 * 文件模型 → 对外的文件信息。
 * <p>
 * 手写而非 MapStruct：访问地址不是模型字段（由存储实现在查询时实时生成），
 * 需要作为额外入参传入，多源参数的自动映射容易产生歧义，这里显式拼装更清楚。
 * <p>
 * {@code fileId} 对外一律用字符串：内部是雪花 BIGINT（19 位），超出 JS
 * {@code Number.MAX_SAFE_INTEGER}（2^53）两个数量级，直接输出 number 前端会丢精度。
 */
public final class FileConverter {

    private FileConverter() {
    }

    /**
     * @param file      文件模型
     * @param accessUrl 实时生成的访问地址
     */
    public static FileUploadResponse toResponse(File file, String accessUrl) {
        if (file == null) {
            return null;
        }
        FileUploadResponse response = new FileUploadResponse();
        response.setFileId(file.getFileId() == null ? null : String.valueOf(file.getFileId()));
        response.setFileName(file.getFileName());
        response.setFileSize(file.getFileSize());
        response.setContentType(file.getContentType());
        response.setBusinessType(file.getBusinessType());
        response.setFileUrl(accessUrl);
        return response;
    }
}

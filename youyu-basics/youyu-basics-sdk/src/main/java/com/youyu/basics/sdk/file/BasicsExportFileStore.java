package com.youyu.basics.sdk.file;

import java.nio.file.Path;

import com.youyu.basics.api.file.FileFeignClient;
import com.youyu.basics.api.file.dto.FileUploadResponse;
import com.youyu.common.exception.GenericErrorCode;
import com.youyu.common.exception.RemoteFaultException;
import com.youyu.common.model.Result;
import com.youyu.framework.export.async.ExportFileStore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 导出文件存储实现：走 basics 文件服务（Feign）持久化，并在同一次调用里回写下载记录。
 * <p>
 * 异步导出框架生成本地临时文件后，将文件 {@link Path} 交由本实现，包装为
 * {@link org.springframework.web.multipart.MultipartFile}，以
 * {@code multipart/form-data} 上传到 {@code POST /internal/file/export-result}，
 * 服务端一次完成「存文件 + 落 file 表 + 标记记录成功」。
 * <p>
 * 由 {@code BasicsFileStoreAutoConfiguration} 自动注册：业务服务引了 basics-sdk 并启用
 * {@link FileFeignClient} 即生效，无需自行实现 {@code ExportFileStore}；
 * 业务自定义实现同类型 bean 时自动让位。
 */
@Slf4j
@RequiredArgsConstructor
public class BasicsExportFileStore implements ExportFileStore {

    private final FileFeignClient fileFeignClient;

    @Override
    public String store(String recordId, String originalName, String contentType, Path file, long size) {
        Result<FileUploadResponse> result = fileFeignClient.exportResult(
                new PathMultipartFile(file, originalName, contentType), recordId, originalName, contentType);
        // 服务端失败返回 Result.error（HTTP 200），必须显式判定，不能只看 data
        if (result == null) {
            throw RemoteFaultException.serverFault(GenericErrorCode.INTERNAL_ERROR, null);
        }
        if (!result.isSuccess()) {
            throw RemoteFaultException.passThrough(result);
        }
        FileUploadResponse resp = result.getData();
        if (resp == null || resp.getFileId() == null) {
            throw new IllegalStateException("导出文件落库失败: 文件服务未返回 fileId");
        }
        log.info("导出文件已落库: recordId={}, fileId={}, size={}", recordId, resp.getFileId(), size);
        return resp.getFileId();
    }
}

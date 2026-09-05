package com.youyu.basics.sdk.file;

import java.nio.file.Path;

import com.youyu.basics.api.file.FileFeignClient;
import com.youyu.basics.api.file.dto.FileUploadResponse;
import com.youyu.framework.export.async.ExportFileStore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 导出文件存储实现：走 basics 文件服务（Feign）持久化并返回文件 ID。
 * <p>
 * 异步导出框架生成本地临时文件后，将文件 {@link Path} 交由本实现，以
 * {@code multipart/form-data} + {@code File} 流式上传到 basics file 服务
 * （本地目录 + 外网域名，见 youyu-basics），返回的 fileId 写入下载中心记录；
 * 访问地址由下载中心凭 fileId 实时向文件服务换取，不落库 URL。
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
    public String store(String originalName, String contentType, Path file) {
        FileUploadResponse resp = fileFeignClient.uploadBytes(file.toFile(), "export", originalName, contentType);
        log.info("导出文件已流式上传至文件服务: fileId={}", resp.getFileId());
        return resp.getFileId();
    }
}

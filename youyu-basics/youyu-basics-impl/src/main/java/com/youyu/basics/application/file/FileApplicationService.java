package com.youyu.basics.application.file;

import java.io.InputStream;
import java.util.Objects;
import java.util.UUID;

import com.youyu.basics.api.file.dto.FileUploadDataRequest;
import com.youyu.basics.api.file.dto.FileUploadRequest;
import com.youyu.basics.api.file.dto.FileUploadResponse;
import com.youyu.basics.application.file.converter.FileConverter;
import com.youyu.basics.domain.file.gateway.FileStorageGateway;
import com.youyu.basics.domain.file.model.File;
import com.youyu.basics.domain.file.repository.FileRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 文件应用服务。
 * <p>
 * 只做编排：生成 fileId → {@link FileStorageGateway} 存储内容 → 经 {@link FileRepository} 落 file 表（失败补偿删除文件）。
 * 存储实现细节（本地目录/OSS）隔离在网关实现侧，替换存储介质应用层零改动。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FileApplicationService {

    private final FileRepository fileRepository;
    private final FileStorageGateway fileStorageGateway;

    /**
     * 上传文件（JSON 携带 byte[]）。
     *
     * @param request 元数据 + 字节内容
     * @return 上传结果（含 fileId / fileUrl）
     */
    public FileUploadResponse uploadData(FileUploadDataRequest request) {
        long contentSize = request.getContent() == null ? 0 : request.getContent().length;
        FileUploadRequest meta = FileUploadRequest.of(request.getFileName(), contentSize,
                request.getContentType(), request.getBusinessType());
        return uploadFile(meta, new java.io.ByteArrayInputStream(request.getContent() == null
                ? new byte[0] : request.getContent()), contentSize);
    }

    /**
     * 上传文件（存储内容并落库）。
     *
     * @param request     元数据（文件名、MIME、业务类型）
     * @param content     文件字节流
     * @param contentSize 内容大小（字节）
     * @return 上传结果（含 fileId / fileUrl）
     */
    public FileUploadResponse uploadFile(FileUploadRequest request, InputStream content, long contentSize) {
        Objects.requireNonNull(content, "文件内容不能为空");

        String fileId = UUID.randomUUID().toString().replace("-", "");

        // 存储内容（网关负责关闭流）
        FileStorageGateway.StoredFile stored;
        try {
            stored = fileStorageGateway.store(fileId, request.getFileName(), content);
        } catch (Exception e) {
            log.error("文件存储失败: fileId={}, fileName={}", fileId, request.getFileName(), e);
            throw new IllegalStateException("文件存储失败: " + e.getMessage(), e);
        }

        // 组装领域模型并落库（创建规则内聚在 File.create）
        File file = File.create(fileId, request.getFileName(), contentSize, request.getContentType(), stored);

        try {
            fileRepository.save(file);
        } catch (Exception e) {
            // 落库失败：回滚已存文件，保持一致性
            fileStorageGateway.delete(stored.storagePath());
            throw new IllegalStateException("文件记录保存失败: " + e.getMessage(), e);
        }

        log.info("文件上传成功: fileId={}, path={}, accessUrl={}", fileId, stored.storagePath(), stored.accessUrl());
        return FileConverter.INSTANCE.toResponse(file);
    }

    /**
     * 删除文件（删除存储文件 + 记录）。
     */
    public void deleteFile(String fileId) {
        File file = fileRepository.findById(fileId);
        if (file == null) {
            return;
        }
        if (file.hasStorage()) {
            fileStorageGateway.delete(file.getStoragePath());
        }
        fileRepository.delete(fileId);
    }

    /**
     * 查询文件信息。
     */
    public FileUploadResponse getFile(String fileId) {
        File file = fileRepository.findById(fileId);
        if (file == null) {
            return null;
        }
        return FileConverter.INSTANCE.toResponse(file);
    }
}

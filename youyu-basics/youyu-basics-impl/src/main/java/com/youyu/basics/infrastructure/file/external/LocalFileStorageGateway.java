package com.youyu.basics.infrastructure.file.external;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

import com.youyu.basics.infrastructure.file.FileStorageProperties;
import com.youyu.basics.domain.file.FileStorageGateway;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;

/**
 * 本地目录存储实现（非 OSS）。
 * <p>
 * 存储布局：{@code localDir}/{yyyyMM}/{fileId}{ext}；访问地址 = domain + 相对路径。
 * 不自行注册为 Bean，由 {@link com.youyu.basics.infrastructure.file.FileStorageConfig}
 * 按配置 {@code youyu.file.storage-type} 装配（默认 local）。
 */
@Slf4j
@RequiredArgsConstructor
public class LocalFileStorageGateway implements FileStorageGateway {

    private final FileStorageProperties storageProperties;

    @Override
    public StoredFile store(String fileId, String fileName, InputStream content) throws IOException {
        String relativePath = buildRelativePath(fileId, extractExtension(fileName));
        Path absolutePath = resolveAbsolute(relativePath);

        Files.createDirectories(absolutePath.getParent());
        try (InputStream in = content) {
            Files.copy(in, absolutePath);
        }
        return new StoredFile(relativePath, buildAccessUrl(relativePath));
    }

    @Override
    public void delete(String storagePath) {
        try {
            Files.deleteIfExists(resolveAbsolute(storagePath));
        } catch (IOException e) {
            // 删除失败仅告警，不阻断业务（孤儿文件可由运维清理）
            log.warn("删除本地文件失败: path={}", storagePath, e);
        }
    }

    /** 相对路径：{yyyyMM}/{fileId}{ext} */
    private String buildRelativePath(String fileId, String extension) {
        String month = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMM"));
        return month + "/" + fileId + extension;
    }

    private String extractExtension(String fileName) {
        if (!StringUtils.hasText(fileName)) {
            return "";
        }
        int dot = fileName.lastIndexOf('.');
        return dot >= 0 ? fileName.substring(dot).toLowerCase() : "";
    }

    private Path resolveAbsolute(String relativePath) {
        String base = storageProperties.getLocalDir();
        return Paths.get(base).toAbsolutePath().normalize().resolve(relativePath).normalize();
    }

    private String buildAccessUrl(String relativePath) {
        String domain = StringUtils.hasText(storageProperties.getDomain())
                ? storageProperties.getDomain()
                : "";
        return domain + "/" + relativePath.replace('\\', '/');
    }
}
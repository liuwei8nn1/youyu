package com.youyu.basics.infrastructure.file.external;

import com.youyu.basics.api.constant.BasicsI18nKey;
import com.youyu.basics.domain.file.FileStorageGateway;
import com.youyu.basics.domain.file.FileTypeDetector;
import com.youyu.basics.domain.file.StoragePathRules;
import com.youyu.basics.domain.file.UploadSlot;
import com.youyu.basics.infrastructure.file.FileStorageProperties;
import com.youyu.common.exception.GenericErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import com.youyu.common.exception.BusinessFaultException;

/**
 * 本地目录存储实现（非对象存储）。
 * <p>
 * 布局：
 * <ul>
 *   <li>临时区 {@code {localDir}/tmp/{fileId}}：PUT 阶段流式写入，<b>不对外暴露</b>；
 *       记录在库中是 PENDING 状态，仓储默认查询不会返回它；</li>
 *   <li>正式区 {@code {localDir}/{businessType}/{ownerUserId}/{yyyyMM}/{fileId}{ext}}：confirm 校验通过后移入。</li>
 * </ul>
 * 上传与下载地址都指向网关（{@code /api/basics/file/put?t=} / {@code /api/basics/file/download?t=}），
 * 令牌由应用层签发，本实现只负责拼 URL。
 * <p>
 * 不自行注册为 Bean，由 {@link com.youyu.basics.infrastructure.file.FileStorageConfig}
 * 按配置 {@code youyu.file.storage-type} 装配（默认 local）。
 */
@Slf4j
@RequiredArgsConstructor
public class LocalFileStorageGateway implements FileStorageGateway {

    /** 临时区目录名（与正式区同盘，保证移动是原子的） */
    private static final String TMP_DIR = "tmp";

    /** 内部导出等无归属场景的目录名 */
    private static final String EXPORT_BIZ = StoragePathRules.EXPORT_BIZ;

    private static final int BUFFER_SIZE = 8192;

    /** 上传令牌所在 query 参数名 */
    private static final String TOKEN_PARAM = "t";

    private final FileStorageProperties properties;

    @Override
    public String storageType() {
        return "local";
    }

    @Override
    public String buildStoragePath(Long fileId, String fileName, String businessType, Long ownerUserId) {
        return StoragePathRules.build(fileId, fileName, businessType, ownerUserId);
    }

    @Override
    public UploadSlot createUploadSlot(Long fileId, String uploadToken) {
        String uploadUrl = baseUrl() + "/api/basics/file/put?" + TOKEN_PARAM + "=" + uploadToken;
        return new UploadSlot(fileId, uploadUrl, false, "POST");
    }

    /**
     * 接收上传字节：流式写临时区，超过大小上限立即中断并删除残片。
     */
    @Override
    public void receive(Long fileId, InputStream content, long contentLength, long maxSize) throws IOException {
        if (contentLength > 0 && contentLength > maxSize) {
            throw BusinessFaultException.of(BasicsI18nKey.FILE_SIZE_EXCEEDED,  maxSize);
        }
        Path tmp = tmpPath(fileId);
        Files.createDirectories(tmp.getParent());
        long written = 0;
        try (InputStream in = content;
             OutputStream out = Files.newOutputStream(tmp,
                     StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)) {
            byte[] buffer = new byte[BUFFER_SIZE];
            int read;
            while ((read = in.read(buffer)) != -1) {
                written += read;
                if (written > maxSize) {
                    throw BusinessFaultException.of(BasicsI18nKey.FILE_SIZE_EXCEEDED,  maxSize);
                }
                out.write(buffer, 0, read);
            }
        } catch (BusinessFaultException e) {
            // 流已由 try-with-resources 关闭，可以安全删除残片
            deleteQuietly(tmp);
            throw e;
        }
    }

    @Override
    public long verifyAndPublish(Long fileId, String storagePath, String fileName, long maxSize) {
        Path tmp = tmpPath(fileId);
        if (!Files.exists(tmp)) {
            throw BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, BasicsI18nKey.FILE_UPLOAD_NOT_FOUND);
        }
        long size;
        try {
            size = Files.size(tmp);
        } catch (IOException e) {
            log.error("读取本地临时文件大小失败: fileId={}, path={}", fileId, tmp, e);
            throw new UncheckedIOException("读取本地临时文件大小失败: fileId=" + fileId, e);
        }
        if (size <= 0) {
            throw BusinessFaultException.of(BasicsI18nKey.FILE_CONTENT_EMPTY);
        }
        if (size > maxSize) {
            deleteQuietly(tmp);
            throw BusinessFaultException.of(BasicsI18nKey.FILE_SIZE_EXCEEDED,  maxSize);
        }
        // 文件头校验：扩展名与实际内容必须一致（挡住「改扩展名传脚本」）
        FileTypeDetector.validate(StoragePathRules.extensionWithDot(fileName), readHead(tmp));

        Path target = resolve(storagePath);
        try {
            Files.createDirectories(target.getParent());
            try {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicFailed) {
                // 跨文件系统时原子移动不可用，退化为普通移动
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            deleteQuietly(tmp);
            log.error("发布本地文件失败: fileId={}, target={}", fileId, target, e);
            throw new UncheckedIOException("发布本地文件失败: fileId=" + fileId, e);
        }
        return size;
    }

    @Override
    public void discard(Long fileId) {
        deleteQuietly(tmpPath(fileId));
    }

    @Override
    public StoredFile store(Long fileId, String fileName, String contentType, String businessType,
                            Long ownerUserId, long contentLength, InputStream content) throws IOException {
        String storagePath = buildStoragePath(fileId, fileName, businessType, ownerUserId);
        Path target = resolve(storagePath);
        Files.createDirectories(target.getParent());
        try (InputStream in = content) {
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
        }
        return new StoredFile(storagePath);
    }

    @Override
    public InputStream openStream(String storagePath) throws IOException {
        return Files.newInputStream(resolve(storagePath));
    }

    /**
     * 本地存储没有「直连」这条路：字节在本机磁盘上，只能由服务端读盘透传。
     * {@code storagePath} / {@code ttlSeconds} 用不上（有效期已写进令牌），保留参数是为了对齐接口。
     */
    @Override
    public String buildAccessUrl(Long fileId, String storagePath, String downloadToken, long ttlSeconds) {
        return baseUrl() + "/api/basics/file/download?" + TOKEN_PARAM + "=" + downloadToken;
    }

    @Override
    public void delete(String storagePath) {
        if (!StringUtils.hasText(storagePath)) {
            return;
        }
        deleteQuietly(resolve(storagePath));
    }

    // ==================== 内部方法 ====================

    /** 临时区路径 */
    private Path tmpPath(Long fileId) {
        return resolve(TMP_DIR + "/" + fileId);
    }

    /**
     * 相对路径 → 绝对路径，并断言不越出根目录。
     * <p>
     * fileId 与目录段都由服务端生成，理论上不会越界；这里是纵深防御，
     * 防止将来有人把外部输入接进 storagePath。
     */
    private Path resolve(String relativePath) {
        Path base = Paths.get(properties.getLocalDir()).toAbsolutePath().normalize();
        Path target = base.resolve(relativePath).normalize();
        if (!target.startsWith(base)) {
            throw BusinessFaultException.of(BasicsI18nKey.FILE_STORAGE_PATH_INVALID);
        }
        return target;
    }

    private byte[] readHead(Path path) {
        try (InputStream in = Files.newInputStream(path)) {
            return in.readNBytes(FileTypeDetector.HEAD_BYTES);
        } catch (IOException e) {
            log.error("读取本地文件头失败: path={}", path, e);
            throw new UncheckedIOException("读取本地文件头失败: path=" + path, e);
        }
    }

    /** 对外基址：未配置时返回空串（拼出相对路径 /api/basics/...） */
    private String baseUrl() {
        String base = properties.getPublicBaseUrl();
        if (!StringUtils.hasText(base)) {
            return "";
        }
        return base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
    }

    private void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException e) {
            log.warn("删除本地文件失败: path={}", path, e);
        }
    }
}

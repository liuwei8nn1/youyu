package com.youyu.basics.infrastructure.file.external;

import com.youyu.basics.api.constant.BasicsI18nKey;
import com.youyu.basics.domain.file.FileStorageGateway;
import com.youyu.basics.domain.file.FileTypeDetector;
import com.youyu.basics.domain.file.StoragePathRules;
import com.youyu.basics.domain.file.UploadSlot;
import com.youyu.basics.infrastructure.file.FileStorageProperties;
import com.youyu.common.exception.GenericErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.CopyObjectRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.MetadataDirective;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PresignedGetObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.time.Duration;
import com.youyu.common.exception.BusinessFaultException;

/**
 * S3 协议对象存储实现（Cloudflare R2 / MinIO / AWS S3 / OSS 兼容端点）。
 * <p>
 * 与本地实现共用同一条 {@link StoragePathRules 路径规则}，差别只在「字节去哪」：
 * <ul>
 *   <li><b>上传直传</b>：presign 签发 <b>预签名 PUT</b>，浏览器把字节直接发给对象存储，
 *       不经过本服务（{@code direct=true}），省掉一次中转；</li>
 *   <li><b>临时区</b>：直传先写 {@code tmp/{fileId}}，confirm 时才 HeadObject 校验并复制到正式路径，
 *       与本地「tmp → 正式区」的两段语义一致；</li>
 *   <li><b>下载直连</b>（默认）：{@link #buildAccessUrl} 签 <b>预签名 GET</b>，流量不经过服务端；
 *       配 {@code direct-download=false} 时退回网关令牌地址，换取「删除即失效 + 限流 + 强制附件」。</li>
 * </ul>
 * <p>
 * <b>两个端点，各管一头</b>：{@code S3Client} 用 {@code endpoint}（可以是内网），
 * 所有预签名（上传 PUT / 下载 GET）都用 {@code public-endpoint} 签 —— 预签名 URL 的 host
 * 参与签名，签给浏览器的地址必须是浏览器能访问到的那个域名。R2 没有内外网之分，留空即可。
 * <p>
 * 不自行注册为 Bean，由 {@link com.youyu.basics.infrastructure.file.FileStorageConfig}
 * 按 {@code youyu.file.storage-type=s3} 装配。
 */
@Slf4j
public class S3FileStorageGateway implements FileStorageGateway, AutoCloseable {

    /** 上传令牌所在 query 参数名（与本地实现一致） */
    private static final String TOKEN_PARAM = "t";

    /** S3 / R2 预签名 URL 的有效期硬上限：7 天（X-Amz-Expires 的协议上限，改不了） */
    private static final long MAX_PRESIGN_SECONDS = 604800L;

    private final FileStorageProperties properties;
    private final FileStorageProperties.S3 config;
    private final S3Client client;
    /** 只给浏览器签名（上传 PUT / 下载 GET），host 必须是 public-endpoint */
    private final S3Presigner browserPresigner;

    public S3FileStorageGateway(FileStorageProperties properties) {
        this.properties = properties;
        this.config = properties.getS3();
        validate(config);
        this.client = buildClient(config);
        this.browserPresigner = buildPresigner(config, browserEndpoint(config));
        log.info("文件存储使用 S3 协议对象存储: endpoint={}, publicEndpoint={}, bucket={}, pathStyle={}, directDownload={}",
                config.getEndpoint(), browserEndpoint(config), config.getBucket(),
                config.isPathStyleAccess(), config.isDirectDownload());
    }

    @Override
    public String storageType() {
        return "s3";
    }

    @Override
    public String buildStoragePath(Long fileId, String fileName, String businessType, Long ownerUserId) {
        return StoragePathRules.build(fileId, fileName, businessType, ownerUserId);
    }

    /**
     * 签发预签名 PUT：客户端直接发给对象存储。
     * <p>
     * <b>不把 Content-Type 签进 URL</b>：签了就必须与请求头逐字节一致（多一个 {@code charset}
     * 都算失配），而前端本来就会带正确的 MIME。对象存储会采用请求头里的 Content-Type，
     * confirm 复制到正式路径时再按扩展名重写一次，不依赖客户端。
     */
    @Override
    public UploadSlot createUploadSlot(Long fileId, String uploadToken) {
        PutObjectRequest request = PutObjectRequest.builder()
                .bucket(config.getBucket())
                .key(tmpKey(fileId))
                .build();
        PresignedPutObjectRequest presigned = browserPresigner.presignPutObject(b -> b
                .signatureDuration(Duration.ofSeconds(properties.getUploadTtlSeconds()))
                .putObjectRequest(request));
        return new UploadSlot(fileId, presigned.url().toString(), true, "PUT");
    }

    /**
     * 对象存储模式不支持服务端中转上传：客户端拿到的是预签名地址，直传 Bucket。
     * <p>
     * 保留这个方法只为满足接口契约，被调用说明前端走了 {@code direct=false} 分支（配置/版本不一致），
     * 明确报错比悄悄写到一个不存在的本地临时区要好。
     */
    @Override
    public void receive(Long fileId, InputStream content, long contentLength, long maxSize) {
        throw BusinessFaultException.of(BasicsI18nKey.FILE_UPLOAD_RELAY_UNSUPPORTED);
    }

    /**
     * 校验并发布：HeadObject 取实测大小 → 读前 8KB 校验文件头 → 复制到正式路径 → 删临时对象。
     * <p>
     * 大小以对象存储实测为准，不信任 presign 时客户端声明值 —— 预签名 PUT 没法限 Content-Length
     * （那是 POST policy 的能力），所以超限只能在这里兜。
     */
    @Override
    public long verifyAndPublish(Long fileId, String storagePath, String fileName, long maxSize) {
        String tmpKey = tmpKey(fileId);
        HeadObjectResponse head = head(tmpKey);

        long size = head.contentLength() == null ? 0L : head.contentLength();
        if (size <= 0) {
            deleteQuietly(tmpKey);
            throw BusinessFaultException.of(BasicsI18nKey.FILE_CONTENT_EMPTY);
        }
        if (size > maxSize) {
            deleteQuietly(tmpKey);
            throw BusinessFaultException.of(BasicsI18nKey.FILE_SIZE_EXCEEDED,  maxSize);
        }
        // 文件头校验：扩展名与实际内容必须一致（挡住「改扩展名传脚本」）
        FileTypeDetector.validate(StoragePathRules.extensionWithDot(fileName), readHead(tmpKey));

        String extension = FileTypeDetector.normalize(StoragePathRules.extensionWithDot(fileName));
        String contentType = FileTypeDetector.contentTypeOf(extension);
        // 元数据 REPLACE：以服务端判定的 MIME 覆盖客户端上传时的值，下载时 Content-Type 才可信
        CopyObjectRequest copy = CopyObjectRequest.builder()
                .sourceBucket(config.getBucket())
                .sourceKey(tmpKey)
                .destinationBucket(config.getBucket())
                .destinationKey(storagePath)
                .metadataDirective(MetadataDirective.REPLACE)
                .contentType(contentType)
                .build();
        try {
            client.copyObject(copy);
            deleteQuietly(tmpKey);
        } catch (S3Exception e) {
            deleteQuietly(tmpKey);
            // 发布（tmp → 正式区）失败是存储系统故障（5xx），不是「文件业务规则不满足」；
            // 供应商错误详情只进日志，别经 {0} 透到响应体
            log.error("S3 发布文件失败: fileId={}, storagePath={}, error={}", fileId, storagePath, describe(e), e);
            throw new IllegalStateException("S3 发布文件失败: fileId=" + fileId + ", storagePath=" + storagePath, e);
        }
        return size;
    }

    @Override
    public void discard(Long fileId) {
        deleteQuietly(tmpKey(fileId));
    }

    @Override
    public StoredFile store(Long fileId, String fileName, String contentType, String businessType,
                            Long ownerUserId, long contentLength, InputStream content) throws IOException {
        if (contentLength <= 0) {
            throw BusinessFaultException.of(BasicsI18nKey.FILE_STORE_LENGTH_REQUIRED);
        }
        String storagePath = buildStoragePath(fileId, fileName, businessType, ownerUserId);
        PutObjectRequest request = PutObjectRequest.builder()
                .bucket(config.getBucket())
                .key(storagePath)
                .contentType(contentType)
                .contentLength(contentLength)
                .build();
        try (InputStream in = content) {
            client.putObject(request, RequestBody.fromInputStream(in, contentLength));
        } catch (S3Exception e) {
            log.error("S3 存储文件失败: storagePath={}, error={}", storagePath, describe(e), e);
            throw new IllegalStateException("S3 存储文件失败: storagePath=" + storagePath, e);
        }
        return new StoredFile(storagePath);
    }

    @Override
    public InputStream openStream(String storagePath) throws IOException {
        GetObjectRequest request = GetObjectRequest.builder()
                .bucket(config.getBucket())
                .key(storagePath)
                .build();
        try {
            return client.getObject(request);
        } catch (S3Exception e) {
            // 接口约定抛 IOException（应用层据此转成「读取文件失败」），不要把 SDK 异常泄露到 web 层
            throw new IOException(describe(e), e);
        }
    }

    /**
     * 访问地址：默认签预签名 GET，浏览器直接拉对象；{@code direct-download=false} 时退回网关令牌地址。
     * <p>
     * <b>直连的语义变化必须知道</b>：预签名 URL 签发后不可撤销，文件被逻辑删除时记录没了、
     * 但物理对象还在桶里（{@code cleanup.deleted-retention-days}，默认 30 天），
     * 链接在有效期内仍能下载。需要「删除即失效」的场景把开关关掉。
     * <p>
     * 有效期按 7 天封顶：{@code X-Amz-Expires} 是协议硬限制，超了会直接签失败。
     */
    @Override
    public String buildAccessUrl(Long fileId, String storagePath, String downloadToken, long ttlSeconds) {
        if (config.isDirectDownload() && StringUtils.hasText(storagePath)) {
            long ttl = Math.max(1, Math.min(ttlSeconds, MAX_PRESIGN_SECONDS));
            PresignedGetObjectRequest presigned = browserPresigner.presignGetObject(b -> b
                    .signatureDuration(Duration.ofSeconds(ttl))
                    .getObjectRequest(GetObjectRequest.builder()
                            .bucket(config.getBucket())
                            .key(storagePath)
                            .build()));
            return presigned.url().toString();
        }
        return baseUrl() + "/api/basics/file/download?" + TOKEN_PARAM + "=" + downloadToken;
    }

    @Override
    public void delete(String storagePath) {
        if (!StringUtils.hasText(storagePath)) {
            return;
        }
        deleteQuietly(storagePath);
    }

    @Override
    public void close() {
        client.close();
        browserPresigner.close();
    }

    // ==================== 内部方法 ====================

    private HeadObjectResponse head(String key) {
        try {
            return client.headObject(HeadObjectRequest.builder()
                    .bucket(config.getBucket())
                    .key(key)
                    .build());
        } catch (NoSuchKeyException e) {
            throw BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, BasicsI18nKey.FILE_UPLOAD_NOT_FOUND);
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                throw BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, BasicsI18nKey.FILE_UPLOAD_NOT_FOUND);
            }
            // 非 404 是存储系统故障：走 5xx，供应商详情只进日志
            log.error("S3 读取文件元数据失败: key={}, error={}", key, describe(e), e);
            throw new IllegalStateException("S3 读取文件元数据失败: key=" + key, e);
        }
    }

    /** 只取前 8KB 做文件头校验，不把整个对象读下来 */
    private byte[] readHead(String key) {
        GetObjectRequest request = GetObjectRequest.builder()
                .bucket(config.getBucket())
                .key(key)
                .range("bytes=0-" + (FileTypeDetector.HEAD_BYTES - 1))
                .build();
        try (ResponseInputStream<GetObjectResponse> in = client.getObject(request)) {
            return in.readNBytes(FileTypeDetector.HEAD_BYTES);
        } catch (IOException | S3Exception e) {
            log.error("S3 读取文件头失败: key={}", key, e);
            if (e instanceof IOException io) {
                throw new UncheckedIOException("S3 读取文件头失败: key=" + key, io);
            }
            throw new IllegalStateException("S3 读取文件头失败: key=" + key, e);
        }
    }

    private void deleteQuietly(String key) {
        try {
            client.deleteObject(DeleteObjectRequest.builder()
                    .bucket(config.getBucket())
                    .key(key)
                    .build());
        } catch (S3Exception e) {
            // 不存在视为已删除；其它错误只告警，不能反过来打断主流程（清理任务会重试）
            if (e.statusCode() != 404) {
                log.warn("删除对象失败: bucket={}, key={}, status={}", config.getBucket(), key, e.statusCode());
            }
        }
    }

    private String tmpKey(Long fileId) {
        String prefix = StringUtils.hasText(config.getTmpPrefix()) ? config.getTmpPrefix() : "tmp";
        return prefix + "/" + fileId;
    }

    /** 对外基址：未配置时返回空串（拼出相对路径 /api/v1/...） */
    private String baseUrl() {
        String base = properties.getPublicBaseUrl();
        if (!StringUtils.hasText(base)) {
            return "";
        }
        return base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
    }

    private static String describe(S3Exception e) {
        String code = e.awsErrorDetails() == null ? null : e.awsErrorDetails().errorCode();
        String message = e.awsErrorDetails() == null ? e.getMessage() : e.awsErrorDetails().errorMessage();
        return (code == null ? "" : code + " ") + (message == null ? "" : message);
    }

    /**
     * 启动即校验：配置缺项、桶名非法都直接让进程起不来。
     * <p>
     * 放到第一次上传才报错的代价太大 —— 那时文件已经 PENDING，用户看到的是"上传失败"，
     * 运维还要翻日志才知道是配置没填。
     */
    private static void validate(FileStorageProperties.S3 cfg) {
        if (cfg == null) {
            throw new IllegalStateException("youyu.file.storage-type=s3 时必须配置 youyu.file.s3");
        }
        require(cfg.getEndpoint(), "youyu.file.s3.endpoint");
        require(cfg.getRegion(), "youyu.file.s3.region");
        require(cfg.getAccessKey(), "youyu.file.s3.access-key");
        require(cfg.getSecretKey(), "youyu.file.s3.secret-key");
        require(cfg.getBucket(), "youyu.file.s3.bucket");
        requireUrl(cfg.getEndpoint(), "youyu.file.s3.endpoint");
        if (StringUtils.hasText(cfg.getPublicEndpoint())) {
            requireUrl(cfg.getPublicEndpoint(), "youyu.file.s3.public-endpoint");
        }
    }

    private static void requireUrl(String value, String name) {
        try {
            URI.create(value);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(name + " 不是合法 URL: " + value);
        }
    }

    private static void require(String value, String name) {
        if (!StringUtils.hasText(value)) {
            throw new IllegalStateException("对象存储配置缺失: " + name);
        }
    }

    private static S3Configuration serviceConfiguration(FileStorageProperties.S3 cfg) {
        return S3Configuration.builder()
                .pathStyleAccessEnabled(cfg.isPathStyleAccess())
                // 关掉分块签名：S3 兼容实现（MinIO/R2）对 STREAMING-AWS4-HMAC-SHA256-PAYLOAD 支持不一，
                // 而我们的文件都有明确长度，用不上
                .chunkedEncodingEnabled(false)
                .build();
    }

    private static StaticCredentialsProvider credentials(FileStorageProperties.S3 cfg) {
        return StaticCredentialsProvider.create(
                AwsBasicCredentials.create(cfg.getAccessKey(), cfg.getSecretKey()));
    }

    private static S3Client buildClient(FileStorageProperties.S3 cfg) {
        return S3Client.builder()
                .endpointOverride(URI.create(cfg.getEndpoint()))
                .region(Region.of(cfg.getRegion()))
                .credentialsProvider(credentials(cfg))
                .serviceConfiguration(serviceConfiguration(cfg))
                .httpClient(UrlConnectionHttpClient.create())
                // SDK 2.30+ 默认给请求加 CRC32 校验头，R2/MinIO 会把校验参数带进预签名 URL，
                // 浏览器裸 PUT 缺同名头就会 SignatureDoesNotMatch；只在上游强制要求时才计算
                .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
                .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
                .build();
    }

    private static S3Presigner buildPresigner(FileStorageProperties.S3 cfg, String endpoint) {
        return S3Presigner.builder()
                .endpointOverride(URI.create(endpoint))
                .region(Region.of(cfg.getRegion()))
                .credentialsProvider(credentials(cfg))
                .serviceConfiguration(serviceConfiguration(cfg))
                .build();
    }

    /**
     * 浏览器端点：{@code public-endpoint} 有值就用它，否则退回 {@code endpoint}。
     * <p>
     * 预签名 URL 的 host 参与签名，所以签发给浏览器的地址必须与浏览器访问的域名一致 ——
     * 这就是「服务端走内网 endpoint、浏览器走公网 endpoint」时不能只配一个的原因。
     */
    private static String browserEndpoint(FileStorageProperties.S3 cfg) {
        return StringUtils.hasText(cfg.getPublicEndpoint()) ? cfg.getPublicEndpoint() : cfg.getEndpoint();
    }
}

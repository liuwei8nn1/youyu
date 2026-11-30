package com.youyu.basics.infrastructure.file;

import com.youyu.basics.domain.file.FileStorageGateway;
import com.youyu.basics.domain.file.FileTokenCodec;
import com.youyu.basics.domain.file.FileUploadPolicy;
import com.youyu.basics.domain.file.ShortLinkPolicy;
import com.youyu.basics.infrastructure.file.external.LocalFileStorageGateway;
import com.youyu.basics.infrastructure.file.external.S3FileStorageGateway;
import com.youyu.basics.infrastructure.security.AesGcmFileTokenCodec;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Set;

/**
 * 文件存储网关装配配置。
 * <p>
 * 由配置 {@code youyu.file.storage-type} 决定装配哪个实现，默认 local。
 * 所有实现的 bean 名统一为 {@code fileStorageGateway}（与接口名一致），
 * 应用侧 {@code @Resource} 按名称即可唯一匹配，切换存储介质应用层零改动。
 * <p>
 * 新增存储实现时，追加一个同名 {@code @Bean} 方法（条件 {@code havingValue = "<类型>"}）即可；
 * 同一时刻仅一个条件命中，互不冲突。
 */
@Configuration
public class FileStorageConfig {

    @Bean("fileStorageGateway")
    @ConditionalOnProperty(prefix = "youyu.file", name = "storage-type",
            havingValue = "local", matchIfMissing = true)
    public FileStorageGateway fileStorageGateway(FileStorageProperties properties) {
        return new LocalFileStorageGateway(properties);
    }

    /**
     * S3 协议对象存储（Cloudflare R2 / MinIO / AWS S3）。
     * <p>
     * 配置缺项在构造阶段就抛异常（启动失败），不拖到第一次上传才暴露；
     * {@code destroyMethod} 显式指定 —— 声明类型是接口，Spring 推断不出实现类的 {@code close()}。
     */
    @Bean(value = "fileStorageGateway", destroyMethod = "close")
    @ConditionalOnProperty(prefix = "youyu.file", name = "storage-type", havingValue = "s3")
    public FileStorageGateway s3FileStorageGateway(FileStorageProperties properties) {
        return new S3FileStorageGateway(properties);
    }

    /**
     * 上传策略：把配置转成领域值对象注入应用层，应用层不直接依赖 {@link FileStorageProperties}。
     */
    @Bean
    public FileUploadPolicy fileUploadPolicy(FileStorageProperties properties) {
        return new FileUploadPolicy(properties.getMaxSize(), properties.getUploadTtlSeconds(),
                properties.getConfirmTtlSeconds(), properties.getDownloadUrlTtlSeconds(),
                properties.getDownloadUrlMaxTtlSeconds(),
                properties.getMaxPendingPerUser(), properties.getMaxTotalBytesPerUser(),
                Set.copyOf(properties.getAllowedExtensions()));
    }

    /**
     * 短链策略：对外基址 + 有效期上限 + 跳转窗口 + 短码长度。
     * <p>
     * 单独一个 bean 而不是塞进 {@code FileUploadPolicy}：短链服务的是「对外长期链接」，
     * 与上传/下载策略没有耦合，混在一起只会让两个 record 都变胖。
     */
    @Bean
    public ShortLinkPolicy shortLinkPolicy(FileStorageProperties properties) {
        FileStorageProperties.ShortLink shortLink = properties.getShortLink();
        return new ShortLinkPolicy(properties.getPublicBaseUrl(), shortLink.getMaxTtlSeconds(),
                shortLink.getRedirectTtlSeconds(), shortLink.getCodeLength());
    }

    /**
     * 文件令牌编解码：上传（只带 fileId）与下载（fileId + 有效期）共用。
     * <p>
     * 启动即校验密钥非空：文件令牌是下载端点的唯一授权凭证（那条路径匿名且免验签），
     * 用弱密钥或空密钥签发的令牌等价于没有签名。让它在启动阶段失败，
     * 好过上线后被人扫出来。
     */
    @Bean
    public FileTokenCodec fileTokenCodec(FileStorageProperties properties) {
        if (properties.getTokenSecret() == null || properties.getTokenSecret().isBlank()) {
            throw new IllegalStateException(
                    "youyu.file.token-secret 未配置：文件令牌密钥必须显式注入（环境变量 FILE_TOKEN_SECRET）");
        }
        return new AesGcmFileTokenCodec(properties);
    }
}

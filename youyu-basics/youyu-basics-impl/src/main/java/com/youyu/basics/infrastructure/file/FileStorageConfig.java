package com.youyu.basics.infrastructure.file;

import com.youyu.basics.domain.file.FileStorageGateway;
import com.youyu.basics.infrastructure.file.external.LocalFileStorageGateway;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 文件存储网关装配配置。
 * <p>
 * 由配置 {@code youyu.file.storage-type} 决定装配哪个实现，默认 local。
 * 所有实现的 bean 名统一为 {@code fileStorageGateway}（与接口名一致），
 * 应用侧 {@code @Resource} 按名称即可唯一匹配，切换存储介质应用层零改动。
 * <p>
 * 后续接入 OSS 时，新增实现类 + 在此追加一个同名 {@code @Bean} 方法（条件
 * {@code havingValue = "oss"}）即可；同一时刻仅一个条件命中，互不冲突。
 */
@Configuration
public class FileStorageConfig {

    @Bean("fileStorageGateway")
    @ConditionalOnProperty(prefix = "youyu.file", name = "storage-type",
            havingValue = "local", matchIfMissing = true)
    public FileStorageGateway fileStorageGateway(FileStorageProperties properties) {
        return new LocalFileStorageGateway(properties);
    }
}

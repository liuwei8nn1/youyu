package com.youyu.basics.sdk.autoconfigure;

import com.youyu.basics.api.file.FileFeignClient;
import com.youyu.basics.sdk.file.BasicsExportFileStore;
import com.youyu.framework.export.async.ExportFileStore;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.*;
import org.springframework.context.annotation.Bean;

/**
 * 导出文件存储 - basics 实现自动配置。
 * <p>
 * 在引了 basics-sdk 且存在 {@link FileFeignClient} 的上下文中，自动为业务服务注入框架
 * {@link ExportFileStore} 的 basics 实现（{@code BasicsExportFileStore}，内部走 Feign multipart
 * 流式上传到 basics file 服务），业务侧无需再自行注册 {@code ExportFileStore} bean。
 * 业务自定义实现同类型 bean 时，本默认实现自动让位（{@code @ConditionalOnMissingBean}）。
 */
@AutoConfiguration
@ConditionalOnClass({ExportFileStore.class, FileFeignClient.class})
public class BasicsFileStoreAutoConfiguration {

    @Bean
    @ConditionalOnBean(FileFeignClient.class)
    @ConditionalOnMissingBean(ExportFileStore.class)
    public ExportFileStore basicsExportFileStore(FileFeignClient fileFeignClient) {
        return new BasicsExportFileStore(fileFeignClient);
    }
}

package com.youyu.basics.sdk.autoconfigure;

import com.youyu.basics.api.file.DownloadRecordFeignClient;
import com.youyu.basics.sdk.file.BasicsDownloadRecordService;
import com.youyu.framework.export.async.DownloadRecordService;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.*;
import org.springframework.context.annotation.Bean;

/**
 * 下载中心记录 - basics 实现自动配置。
 * <p>
 * 在引了 basics-sdk 且存在 {@link DownloadRecordFeignClient} 的上下文中，
 * 提供框架 {@link DownloadRecordService} 的 basics 实现（Feign → basics 的 yy_download_record 表），
 * 实现开箱即用；未引 basics-sdk 时框架无该 SPI 实现，异步导出在任务提交时返回明确错误提示。
 */
@AutoConfiguration
@ConditionalOnClass(DownloadRecordService.class)
public class BasicsDownloadRecordAutoConfiguration {

    @Bean
    @ConditionalOnBean(DownloadRecordFeignClient.class)
    @ConditionalOnMissingBean(DownloadRecordService.class)
    public DownloadRecordService basicsDownloadRecordService(DownloadRecordFeignClient client) {
        return new BasicsDownloadRecordService(client);
    }
}

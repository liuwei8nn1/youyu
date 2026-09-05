package com.youyu.starter.autoconfigure.export;

import java.util.List;

import com.youyu.framework.export.advice.ExportResponseBodyAdvice;
import com.youyu.framework.export.async.*;
import com.youyu.framework.export.config.ExportProperties;
import com.youyu.framework.export.interceptor.ExportInterceptor;
import com.youyu.framework.export.writer.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.*;

/**
 * 导出能力自动配置。
 * <p>
 * 注册：
 * <ul>
 *   <li>导出一次性写入器：FesodExportWriter（默认，支持 CSV/XLSX）、CsvUtilExportWriter（备选，CSV）</li>
 *   <li>导出分批写入器：FesodBatchExportWriter（大数据量流式导出，支持 CSV/XLSX）</li>
 *   <li>导出配置：ExportProperties（youyu.export.*）</li>
 *   <li>导出拦截器：ExportInterceptor（识别 export 参数）</li>
 *   <li>导出响应增强：ExportResponseBodyAdvice（同步流式 / 退化全量 / 异步提交任务）</li>
 *   <li>下载中心记录服务：默认内存实现（占位，待数据库 + 文件服务落地替换）</li>
 * </ul>
 */
@Configuration
@ConditionalOnClass({ExportInterceptor.class, ExportResponseBodyAdvice.class})
@EnableConfigurationProperties(ExportProperties.class)
public class ExportAutoConfiguration {

    /**
     * 默认一次性导出写入器（fesod-sheet，支持 CSV/XLSX）。
     */
    @Bean
    @ConditionalOnMissingBean(name = FesodExportWriter.BEAN_NAME)
    public FesodExportWriter fesodExportWriter() {
        return new FesodExportWriter();
    }

    /**
     * 备选一次性导出写入器（自研 CsvUtil，仅 CSV）。
     */
    @Bean
    @ConditionalOnMissingBean(name = CsvUtilExportWriter.BEAN_NAME)
    public CsvUtilExportWriter csvUtilExportWriter() {
        return new CsvUtilExportWriter();
    }

    /**
     * 分批写入导出器（大数据量流式导出，支持 CSV/XLSX）。
     * <p>
     * <b>无状态工厂</b>：单例并发复用安全，每次 {@code start()} 返回独立会话 Handler，
     * 会话状态由 Handler 独占持有。
     */
    @Bean
    @ConditionalOnMissingBean(name = FesodBatchExportWriter.BEAN_NAME)
    public FesodBatchExportWriter fesodBatchExportWriter() {
        return new FesodBatchExportWriter();
    }

    /**
     * 导出请求识别拦截器。
     */
    @Bean
    @ConditionalOnMissingBean(ExportInterceptor.class)
    public ExportInterceptor exportInterceptor() {
        return new ExportInterceptor();
    }

    /**
     * 导出响应增强。
     */
    @Bean
    @ConditionalOnMissingBean(ExportResponseBodyAdvice.class)
    public ExportResponseBodyAdvice exportResponseBodyAdvice(ObjectProvider<List<ExportWriter>> writerProvider,
                                                             ObjectProvider<List<BatchExportWriter>> batchWriterProvider,
                                                             ObjectProvider<DownloadRecordService> recordServiceProvider,
                                                             ObjectProvider<ExportFileStore> fileStoreProvider,
                                                             ExportProperties exportProperties) {
        return new ExportResponseBodyAdvice(writerProvider, batchWriterProvider,
                recordServiceProvider, fileStoreProvider, exportProperties);
    }
}
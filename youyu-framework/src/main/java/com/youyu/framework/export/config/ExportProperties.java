package com.youyu.framework.export.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 导出配置属性。
 * <p>
 * 配置示例：
 * <pre>
 * youyu:
 *   export:
 *     max-rows: 100000     # 导出上限（行），超出直接报错
 *     batch-size: 2000     # 分批取数的每批条数（同步/异步共用）
 * </pre>
 */
@Data
@ConfigurationProperties(prefix = "youyu.export")
public class ExportProperties {

    /**
     * 导出行数上限。
     * <p>
     * provider.count() 超过该值直接报错，避免全量/分批拖垮数据库。
     * 单方法可通过 {@code @Export(maxRows=...)} 覆盖。
     */
    private long maxRows = 100_000L;

    /**
     * 分批取数每批条数（同步/异步导出统一使用；STREAM 模式按此攒批）。
     */
    private int batchSize = 5;
}
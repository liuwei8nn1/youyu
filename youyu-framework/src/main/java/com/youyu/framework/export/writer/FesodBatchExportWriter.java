package com.youyu.framework.export.writer;

import java.io.IOException;
import java.io.OutputStream;
import java.util.*;

import com.youyu.framework.export.annotation.ExportFormat;
import com.youyu.framework.export.context.ExportContext;
import lombok.extern.slf4j.Slf4j;
import org.apache.fesod.sheet.ExcelWriter;
import org.apache.fesod.sheet.FesodSheet;
import org.apache.fesod.sheet.support.ExcelTypeEnum;
import org.apache.fesod.sheet.write.builder.ExcelWriterBuilder;
import org.apache.fesod.sheet.write.builder.ExcelWriterSheetBuilder;
import org.apache.fesod.sheet.write.metadata.WriteSheet;

/**
 * 基于 fesod-sheet 的分批写入导出器（大数据量流式导出，支持 CSV/XLSX）。
 * <p>
 * 使用 fesod 原始 {@link ExcelWriter} 的分批写能力：
 * <pre>
 *   ExcelWriter excelWriter = FesodSheet.write(output).excelType(...).charset(...).head(...).build();
 *   excelWriter.write(batch1, writeSheet);
 *   excelWriter.write(batch2, writeSheet);
 *   excelWriter.finish();
 * </pre>
 * 通过重复调用 {@code write(batch, writeSheet)} 逐批追加、最后 {@code finish()} 一次收尾，
 * 内存占用恒定，适配大表导出。单列表头用程序化 {@code head} 保证；列顺序与字段选取交由
 * {@code includeColumnFieldNames + orderByIncludeColumn}。
 * <p>
 * <b>本类无状态</b>：仅作为工厂，单例并发复用安全；每次 {@link #start} 产出一个独立的
 * {@link Handler}（内部独占持有 ExcelWriter/WriteSheet），会话之间互不干扰。
 */
@Slf4j
public class FesodBatchExportWriter implements BatchExportWriter {

    /** Bean 名称 */
    public static final String BEAN_NAME = "fesodBatchExportWriter";

    @Override
    public boolean supports(ExportFormat format) {
        return format == ExportFormat.CSV || format == ExportFormat.XLSX;
    }

    @Override
    public Handler start(ExportContext context, OutputStream output) throws IOException {
        try {
            ExcelTypeEnum excelType = context.format() == ExportFormat.XLSX
                    ? ExcelTypeEnum.XLSX
                    : ExcelTypeEnum.CSV;

            List<List<String>> head = context.buildHead();

            // 不能让 fesod 在 finish() 里关闭我们传入的流：同步导出时该流是 servlet 响应流，
            // 被业务代码 close() 会抛 AsyncRequestNotUsableException。
            // autoCloseStream(false) 只挡得住 fesod 对流的直接 close；CSV 还有一条不受它
            // 控制的关闭链（CsvSheet.close() → CSVPrinter.close() → 底层 PrintWriter），
            // 由 NoCloseOutputStream 在边界切断（详见其类注释）。
            ExcelWriterBuilder builder = FesodSheet.write(new NoCloseOutputStream(output))
                    .excelType(excelType)
                    .charset(context.charset())
                    .head(head)
                    .autoCloseStream(false);
            if (excelType == ExcelTypeEnum.CSV) {
                builder = builder.withBom(context.withBom());
            }

            // 构造配置好列顺序/字段选取的 WriteSheet。
            // 注意：不能用 builder.sheet()（fesod 会在内部额外 build() 一个从未使用的 ExcelWriter，
            // 该孤儿 writer 创建了 CsvWorkbook 却从不 createSheet，被 GC 回收时 finalize()
            // 触发 CsvWorkbook.write → csvSheet.close() 抛 NPE，打印 "Destroy object failed"）。
            // 这里先只 build 出唯一的 excelWriter，再用其公开构造器复用同一实例配置 WriteSheet，
            // 全程只有一个 writer，我们正常 write + finish，GC 回收时 finalize 为 no-op。
            ExcelWriter excelWriter = builder.build();
            ExcelWriterSheetBuilder sheetBuilder = new ExcelWriterSheetBuilder(excelWriter)
                    .needHead(true)
                    .includeColumnFieldNames(context.getFieldNames())
                    .orderByIncludeColumn(true);
            WriteSheet writeSheet = sheetBuilder.build();
            return new FesodHandler(excelWriter, writeSheet);
        } catch (Exception e) {
            log.error("fesod 分批导出初始化失败: format={}, filename={}", context.format(), context.filename(), e);
            throw new IOException("导出初始化失败: " + e.getMessage(), e);
        }
    }

    /**
     * 一次 fesod 导出会话：独占持有 ExcelWriter 与 WriteSheet，会话结束即废弃。
     */
    private static final class FesodHandler implements Handler {

        private ExcelWriter excelWriter;
        private WriteSheet writeSheet;

        FesodHandler(ExcelWriter excelWriter, WriteSheet writeSheet) {
            this.excelWriter = excelWriter;
            this.writeSheet = writeSheet;
        }

        @Override
        public void writeBatch(Collection<?> batch) throws IOException {
            if (batch == null || batch.isEmpty()) {
                return;
            }
            excelWriter.write(batch, writeSheet);
        }

        @Override
        public void finish() {
            if (excelWriter != null) {
                excelWriter.finish();
                excelWriter = null;
                writeSheet = null;
            }
        }

        /**
         * 幂等释放。异常路径（writeBatch 中途失败）下也必须 finish 释放 fesod 内部
         * 持有的临时资源，但吞掉二次异常，避免掩盖原始业务错误。
         */
        @Override
        public void close() {
            if (excelWriter == null) {
                return;
            }
            try {
                excelWriter.finish();
            } catch (Exception e) {
                log.warn("fesod 导出会话资源释放失败", e);
            } finally {
                excelWriter = null;
                writeSheet = null;
            }
        }
    }
}

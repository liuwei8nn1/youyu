package com.youyu.framework.export.writer;

import java.io.IOException;
import java.io.OutputStream;
import java.util.*;

import com.youyu.framework.export.annotation.ExportFormat;
import com.youyu.framework.export.context.ExportContext;
import lombok.extern.slf4j.Slf4j;
import org.apache.fesod.sheet.FesodSheet;
import org.apache.fesod.sheet.support.ExcelTypeEnum;

/**
 * 基于 fesod-sheet（Apache Fesod/FastExcel）的默认导出写入器。
 * <p>
 * 支持 CSV / XLSX 双格式：
 * <ul>
 *   <li>表头：使用 {@code @Export(i18nPrefix=...)} 国际化后的字段文案，程序化写入</li>
 *   <li>字段：使用 {@code includeColumnFieldNames} 按 {@code @Export(value=...)} 顺序选取并排序</li>
 *   <li>CSV：带 BOM，防 Excel 打开中文乱码；流式写出，适配大数据量</li>
 * </ul>
 */
@Slf4j
public class FesodExportWriter implements ExportWriter {

    /** Bean 名称，用于 @ConditionalOnMissingBean(name=...) 条件判断 */
    public static final String BEAN_NAME = "fesodExportWriter";

    @Override
    public boolean supports(ExportFormat format) {
        return format == ExportFormat.CSV || format == ExportFormat.XLSX;
    }

    @Override
    public void write(ExportContext context, OutputStream output) throws IOException {
        ExcelTypeEnum excelType = switch (context.format()) {
            case XLSX -> ExcelTypeEnum.XLSX;
            default -> ExcelTypeEnum.CSV;
        };

        List<List<String>> head = context.buildHead();

        try {
            // 包一层 NoCloseOutputStream：CSV 路径的 CSVPrinter.close() 会无条件关闭底层流，
            // autoCloseStream(false) 拦不住这条链，必须靠代理流切断（详见 NoCloseOutputStream 类注释）
            var builder = FesodSheet.write(new NoCloseOutputStream(output))
                    .excelType(excelType)
                    .charset(context.charset())
                    .head(head)
                    .autoCloseStream(false);
            if (excelType == ExcelTypeEnum.CSV) {
                builder = builder.withBom(context.withBom());
            }

            builder.sheet()
                    .needHead(true)
                    .includeColumnFieldNames(context.getFieldNames())
                    .orderByIncludeColumn(true)
                    .doWrite(context.getData());
        } catch (Exception e) {
            log.error("fesod-sheet 导出失败: format={}, filename={}", context.format(), context.filename(), e);
            throw new IOException("导出文件生成失败: " + e.getMessage(), e);
        }
    }

}

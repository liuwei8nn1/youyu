package com.youyu.framework.export.writer;

import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;

import com.youyu.common.util.CsvUtil;
import com.youyu.framework.export.annotation.ExportFormat;
import com.youyu.framework.export.context.ExportContext;

/**
 * 基于框架自研 {@link CsvUtil} 的轻量导出写入器（备选实现，仅支持 CSV）。
 * <p>
 * 零额外依赖，逻辑简单；当默认的 fesod-sheet 引擎在特定环境不可用或不满足需求时，
 * 可切换为该实现。
 * <p>
 * 注意：CsvUtil 本身不写 BOM，本实现按 {@code @Export(withBom=...)} 手动补 BOM 以避免中文乱码。
 */
public class CsvUtilExportWriter implements ExportWriter {

    /** Bean 名称，用于 @ConditionalOnMissingBean(name=...) 条件判断 */
    public static final String BEAN_NAME = "csvUtilExportWriter";

    /** UTF-8 BOM */
    private static final byte[] UTF8_BOM = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};

    @Override
    public boolean supports(ExportFormat format) {
        return format == ExportFormat.CSV;
    }

    @Override
    public void write(ExportContext context, OutputStream output) throws IOException {
        // 遵守 @Export(charset) 契约；BOM 仅对 UTF-8 有效（写入其他编码反而破坏文件头）
        boolean writeBom = context.withBom() && StandardCharsets.UTF_8.equals(context.charset());
        if (writeBom) {
            output.write(UTF8_BOM);
        }
        Writer writer = new OutputStreamWriter(output, context.charset());
        CsvUtil.exportToCsvStream(context.getData(), writer,
                context.fieldNamesArray(),
                context.getHeaders().toArray(new String[0]));
        writer.flush();
    }
}

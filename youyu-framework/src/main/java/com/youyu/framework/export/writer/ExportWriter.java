package com.youyu.framework.export.writer;

import java.io.IOException;
import java.io.OutputStream;

import com.youyu.framework.export.annotation.ExportFormat;
import com.youyu.framework.export.context.ExportContext;

/**
 * 导出写入器接口。
 * <p>
 * 抽象"导出数据到输出流的格式引擎"，开放扩展：
 * <ul>
 *   <li>{@link FesodExportWriter}：默认实现，基于 fesod-sheet（Apache Fesod/FastExcel），支持 CSV/XLSX 双格式</li>
 *   <li>{@link CsvUtilExportWriter}：备选实现，基于框架自研 CsvUtil（仅 CSV）</li>
 * </ul>
 * <p>
 * 后续如需新增格式（如自定义 XLSX 风格/模板填充）或替换底层引擎，
 * 只需新增一个实现类并注册即可，无需改动注解、切面与业务代码。
 */
public interface ExportWriter {

    /**
     * 当前写入器是否支持指定格式。
     */
    boolean supports(ExportFormat format);

    /**
     * 将数据写入输出流（含表头）。
     *
     * @param context   导出上下文（字段、表头、格式等）
     * @param output    目标输出流
     * @throws IOException 写出失败
     */
    void write(ExportContext context, OutputStream output) throws IOException;
}

package com.youyu.framework.export.context;

import java.nio.charset.Charset;
import java.util.*;

import com.youyu.framework.export.annotation.Export;
import com.youyu.framework.export.annotation.ExportFormat;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.Getter;

/**
 * 导出上下文，携带一次导出所需的全部参数。
 */
@Getter
public class ExportContext {

    /** 标注的方法上的 @Export 元信息 */
    private final Export export;

    /** 导出字段列表（有序） */
    private final List<String> fieldNames;

    /** 每个字段对应的表头文案（国际化后，与 fieldNames 一一对应） */
    private final List<String> headers;

    /** 导出的数据行 */
    private final List<?> data;

    /** 请求对象 */
    private final HttpServletRequest request;

    /** 响应对象（同步导出时写入） */
    private final HttpServletResponse response;

    /** 语言 */
    private final Locale locale;

    /** 解析后的导出格式（请求参数 exportFormat 优先于 @Export.format()），null 时回落到注解值 */
    private final ExportFormat format;

    public ExportContext(Export export, List<String> fieldNames, List<String> headers,
                         List<?> data, HttpServletRequest request, HttpServletResponse response,
                         Locale locale, ExportFormat format) {
        this.export = export;
        this.fieldNames = fieldNames;
        this.headers = headers;
        this.data = data;
        this.request = request;
        this.response = response;
        this.locale = locale;
        this.format = format;
    }

    /**
     * 生成脱离 request/response 的副本，供异步后台线程使用。
     * <p>
     * 异步导出中请求对象随请求结束被容器回收复用，后台线程不得继续持有，
     * 故提交任务前剥离；仅保留文件生成所需的纯值元信息。
     */
    public ExportContext detach() {
        return new ExportContext(export, fieldNames, headers, data, null, null, locale, format);
    }

	public ExportFormat format() {
        return format != null ? format : export.format();
    }

    public String filename() {
        return export.filename();
    }

    public String charsetName() {
        return export.charset();
    }

    public Charset charset() {
        return Charset.forName(charsetName());
    }

    public boolean withBom() {
        return export.withBom();
    }

	public String[] fieldNamesArray() {
        return fieldNames.toArray(new String[0]);
    }

    /**
     * 构造程序化表头：每个字段一列。
     */
    public List<List<String>> buildHead() {
        List<String> headers = this.getHeaders();
        if (headers == null) {
            return Collections.emptyList();
        }
        List<List<String>> head = new ArrayList<>(headers.size());
        for (String header : headers) {
            head.add(Collections.singletonList(header == null ? "" : header));
        }
        return head;
    }

}

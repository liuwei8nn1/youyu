package com.youyu.framework.export.advice;

import com.youyu.common.constant.BaseI18nKey;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import com.baomidou.mybatisplus.extension.plugins.pagination.PageDTO;
import com.youyu.common.model.Result;
import com.youyu.common.i18n.I18N;
import com.youyu.framework.context.MerchantContextHolder;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.framework.context.UserContextUtils;
import com.youyu.common.context.UserInfo;
import com.youyu.framework.context.web.util.TraceIdGenerator;
import com.youyu.framework.context.web.util.ServletUtil;
import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.framework.export.annotation.Export;
import com.youyu.framework.export.annotation.ExportFormat;
import com.youyu.framework.export.async.DownloadRecordService;
import com.youyu.framework.export.async.ExportFileStore;
import com.youyu.framework.export.config.ExportProperties;
import com.youyu.framework.export.context.ExportContext;
import com.youyu.framework.export.interceptor.ExportContextHolder;
import com.youyu.framework.export.provider.ExportDataProvider;
import com.youyu.framework.export.provider.ExportFetchMode;
import com.youyu.framework.export.writer.BatchExportWriter;
import com.youyu.framework.export.writer.ExportWriter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.*;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

/**
 * 导出响应增强。
 * <p>
 * 仅对标注了 {@link Export} 且前端携带 {@code export=1} 的请求生效，在响应体被序列化为 JSON 之前：
 * <ul>
 *   <li>登记了 {@link ExportDataProvider}：框架代管取数——先 count 上限检查，超限直接报错；
 *       否则按 {@code fetchMode()} 分批取数并逐批写入，内存占用恒定（同步流式 / 异步均走此路径）</li>
 *   <li>未登记 provider：退化为"业务已全量查"的导出（向后兼容，导出请求下 pageSize=-1 全量查询）——
 *       同步直接写响应流；异步将全量数据快照包装为静态数据源，在后台生成文件</li>
 * </ul>
 * 未标注 {@link Export} 或未带 export 参数时，原样放行（正常 JSON）。
 */
@Slf4j
@ControllerAdvice
public class ExportResponseBodyAdvice implements ResponseBodyAdvice<Object> {

    private final ObjectProvider<List<ExportWriter>> writerProvider;
    private final ObjectProvider<List<BatchExportWriter>> batchWriterProvider;
    private final ObjectProvider<DownloadRecordService> recordServiceProvider;
    private final ObjectProvider<ExportFileStore> fileStoreProvider;
    private final ExportProperties exportProperties;

    public ExportResponseBodyAdvice(ObjectProvider<List<ExportWriter>> writerProvider,
                                    ObjectProvider<List<BatchExportWriter>> batchWriterProvider,
                                    ObjectProvider<DownloadRecordService> recordServiceProvider,
                                    ObjectProvider<ExportFileStore> fileStoreProvider,
                                    ExportProperties exportProperties) {
        this.writerProvider = writerProvider;
        this.batchWriterProvider = batchWriterProvider;
        this.recordServiceProvider = recordServiceProvider;
        this.fileStoreProvider = fileStoreProvider;
        this.exportProperties = exportProperties;
    }

    @Override
    public boolean supports(MethodParameter returnType, @NonNull Class<? extends HttpMessageConverter<?>> converterType) {
        return returnType.getMethod() != null && returnType.getMethod().isAnnotationPresent(Export.class);
    }

    @Override
    public Object beforeBodyWrite(Object body, @NonNull MethodParameter returnType, @NonNull MediaType selectedContentType,
                                  @NonNull Class<? extends HttpMessageConverter<?>> selectedConverterType,
                                  @NonNull ServerHttpRequest request, @NonNull ServerHttpResponse response) {
        HttpServletRequest httpRequest = nativeRequest(request);
        HttpServletResponse httpResponse = nativeResponse(response);

        if (body == null) {
            return null;
        }

        // 非导出请求：正常 JSON
        if (!ExportContextHolder.isExportRequest(httpRequest)) {
            return body;
        }

        Export export = Objects.requireNonNull(returnType.getMethod()).getAnnotation(Export.class);

        // 解析字段与表头（国际化）
        List<String> fieldNames = parseFieldNames(export.value());
        List<String> headers = buildHeaders(export, fieldNames);

        // 解析导出格式：优先请求参数 exportFormat，其次 @Export.format()（传入 context 供写入器使用）
        ExportFormat format = resolveFormat(export, httpRequest);

        // 数据源（业务通过 ExportContextHolder.setProvider 登记），存在则框架代管分批取数
        ExportDataProvider<?> provider = ExportContextHolder.getProvider(httpRequest);
        boolean useProvider = provider != null;

        ExportContext context = new ExportContext(export, fieldNames, headers, useProvider ? List.of() : extractRows(body),
                httpRequest, httpResponse, I18N.localeSupplier.get(), format);

        // 异步导出
        if (ExportContextHolder.isAsyncExportRequest(httpRequest)) {
            return handleAsyncExport(context, provider);
        }

        // 同步导出
        int maxRows = resolveMaxRows(export);
        try {
            if (useProvider) {
                doStreamingExport(context, provider, maxRows, httpResponse::getOutputStream);
            } else {
                doSyncExport(context, httpResponse);
            }
        } catch (ExportLimitExceededException e) {
            // count 上限检查发生在写流之前，响应未提交，可安全返回 JSON 错误体
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("导出失败: method={}, filename={}", returnType.getMethod().getName(), export.filename(), e);
            if (httpResponse != null && httpResponse.isCommitted()) {
                // 下载流已开始：响应已提交，无法再返回 JSON 错误体。
                // 记录日志并中止后续写出，让客户端因流截断感知下载失败，避免静默产出损坏文件。
                return null;
            }
            return Result.error("导出失败: " + e.getMessage());
        }
        return null;
    }

    // ==================== 同步导出 ====================

    /**
     * 一次性全量导出（未登记 provider 的兜底路径）。
     */
    private void doSyncExport(ExportContext context, HttpServletResponse response) throws IOException {
        String fileName = context.filename() + "." + context.format().extension();
        ServletUtil.responseHeaderForDownload(context.getRequest(), response, fileName);

        ExportWriter writer = resolveWriter(context.format());
        if (writer == null) {
            throw new IllegalStateException("当前格式缺少导出实现: " + context.format());
        }
        response.setCharacterEncoding(context.charsetName());
        try (OutputStream out = response.getOutputStream()) {
            writer.write(context, out);
        }
        response.flushBuffer();
    }

    /**
     * 分批流式导出（登记 provider 的路径）：count 上限检查 + 按模式分批取数逐批写入。
     */
    private void doStreamingExport(ExportContext context, ExportDataProvider<?> provider,
                                   int maxRows, OutputSource outputSource) throws IOException {
        BatchExportWriter writer = resolveBatchWriter(context.format());
        if (writer == null) {
            throw new IllegalStateException("当前格式缺少分批导出实现: " + context.format());
        }

        // count 上限检查：超限直接报错
        long total = provider.count();
        if (total > maxRows) {
            throw new ExportLimitExceededException(I18N.msg(BaseI18nKey.EXPORT_LIMIT_EXCEEDED, maxRows));
        }

        String fileName = context.filename() + "." + context.format().extension();
        // 同步：先写下载响应头
        if (context.getResponse() != null) {
            ServletUtil.responseHeaderForDownload(context.getRequest(), context.getResponse(), fileName);
        }

        OutputStream output = outputSource.open();
        try (BatchExportWriter.Handler handler = writer.start(context, output)) {
            fetchAndWrite(context, provider, handler);
            handler.finish();
        }
    }

    /**
     * 按取数模式驱动分批循环，逐批交给会话 Handler。
     * <p>
     * provider 以 {@code ExportDataProvider<?>} 存取，写器不依赖元素类型 T（按字段名反射取值），
     * 此处退化用 raw 类型访问即可。
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private void fetchAndWrite(ExportContext context, ExportDataProvider<?> provider,
                               BatchExportWriter.Handler writer) throws IOException {
	    int pageSize = exportProperties.getBatchSize();
        ExportFetchMode mode = provider.fetchMode();
        switch (mode) {
            case CURSOR, OFFSET -> {
                long pageNum = 1;
                Object lastRow = null;
                while (true) {
                    Page<?> p = ((ExportDataProvider) provider).fetchNextBatch(pageNum, pageSize, lastRow);
                    List<?> records = p == null ? null : p.getRecords();
                    if (records == null || records.isEmpty()) {
                        break;
                    }
                    writer.writeBatch(records);
                    lastRow = records.getLast();
                    if (records.size() < pageSize) {
                        break;
                    }
                    if (mode == ExportFetchMode.OFFSET) {
                        pageNum++;
                    }
                    // CURSOR 模式：页码恒定 1，靠 lastRow 推进
                }
            }
            case STREAM -> ((ExportDataProvider) provider).stream((Consumer<List<?>>) list -> {
                try {
                    writer.writeBatch(list);
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            }, pageSize);
        }
    }

    // ==================== 异步导出 ====================

    /**
     * 异步导出：立即返回下载任务ID，后台代管 count/分批取数/写文件。
     */
    private Object handleAsyncExport(ExportContext context, ExportDataProvider<?> provider) {
        DownloadRecordService recordService = recordServiceProvider.getIfAvailable();
        if (recordService == null) {
            log.warn("未接入下载中心(DownloadRecordService)，异步导出暂不可用，请使用同步导出");
            return Result.error("异步导出暂不可用（未接入下载中心），请使用同步导出");
        }
        ExportFileStore fileStore = fileStoreProvider.getIfAvailable();
        if (fileStore == null) {
            log.warn("未接入文件存储(ExportFileStore)，异步导出暂不可用，请使用同步导出");
            return Result.error("异步导出暂不可用（未接入文件存储），请使用同步导出");
        }
        // 未登记 provider 时兜底：导出请求下业务走 pageSize=-1 全量查询，
        // controller 返回值即为全量数据快照，包装成静态数据源供后台线程复用写入流程

        // 在请求线程内解析用户身份（网关 YY-User-Id 请求头）；
        // 异步线程中请求对象已被容器回收，不能再读取
        Long userId = UserContextUtils.extractUserId(context.getRequest());

        Export export = context.getExport();
        String type = export.type() == null || export.type().isBlank() ? null : export.type();
        String subType = export.subType() == null || export.subType().isBlank() ? null : export.subType();
        String filename = context.filename() + "." + context.format().extension();
        String recordId = recordService.create(userId, filename, type, subType, null);
        log.info("创建异步导出任务: id={}, userId={}, filename={}, type={}, subType={}", recordId, userId, filename, type, subType);

        int maxRows = resolveMaxRows(export);
        final String id = recordId;
        final ExportDataProvider<?> snapshotProvider = provider != null
                ? provider
                : listBackedProvider(context.getData());
        // 剥离 request/response，后台线程只持有文件生成所需的纯值元信息
        final ExportContext detachedContext = context.detach();

        // 后台线程没有请求线程的 ThreadLocal 上下文：不显式传递的话，仓储层
        // MerchantScopedRepositoryImpl 会因「无登录上下文」fail closed 抛异常。
        // 传完整 UserInfo（不可变、可安全跨线程），而不是用 MerchantContextHolder.runAsPlatform：
        // 后者等于声明「平台身份」，会把商户员工的查询范围放大到全平台，属于越权。
        final UserInfo userInfo = UserContextHolder.getUserInfo();
        // 后台线程同样没有 MDC（Log4j2 ThreadContext）里的 TraceId，
        // 不传播会导致后台 Feign 调用断链、生成新根 TraceId。
        final String traceId = TraceIdGenerator.getCurFullTraceId();

        Thread.startVirtualThread(() -> {
            UserContextHolder.setUserInfo(userInfo);
            // 商户号同样要带过去：仓储从 MerchantContextHolder 读，缺了会 fail closed
            MerchantContextHolder.setMerchantId(userInfo.getMerchantId());
            if (traceId != null) {
                MDC.put(TraceIdGenerator.TRACE_ID, traceId);
            }
            try {
                doAsyncFileWrite(detachedContext, id, filename, snapshotProvider, maxRows);
            } finally {
                if (traceId != null) {
                    MDC.remove(TraceIdGenerator.TRACE_ID);
                }
                UserContextHolder.clear();
                MerchantContextHolder.clear();
            }
        });

        return Result.success(recordId).setMessage("导出任务已提交，请到下载中心下载");
    }

    /**
     * 列表数据兜底数据源（未登记 ExportDataProvider 的异步导出路径）。
     * <p>
     * 导出请求下 {@code ProxyRequest.getPage()} 会把 pageSize 强制置为 -1，
     * 业务未登记 provider 时执行的即全量查询，controller 返回值就是全量数据快照；
     * 将其包装为静态数据源，复用后台文件写入流程（count 上限检查照常生效）。
     * <p>
     * 大数据量场景仍建议业务登记 provider 走分批取数，避免全量数据常驻内存。
     */
    private <T> ExportDataProvider<T> listBackedProvider(List<T> rows) {
        return new ExportDataProvider<>() {
            @Override
            public long count() {
                return rows.size();
            }

            @Override
            public ExportFetchMode fetchMode() {
                return ExportFetchMode.STREAM;
            }

            @Override
            public Page<T> fetchNextBatch(long pageNum, int pageSize, T lastRow) {
                // 静态数据源只走 stream 取数，不会进入分批路径
                throw new UnsupportedOperationException("静态数据源(未登记 provider 的兜底路径)不支持分批取数");
            }

            @Override
            public void stream(Consumer<List<T>> batchConsumer, int pageSize) {
                for (int from = 0; from < rows.size(); from += pageSize) {
                    batchConsumer.accept(rows.subList(from, Math.min(from + pageSize, rows.size())));
                }
            }
        };
    }

    /**
     * 后台文件写入：批量生成本地临时文件，上传文件服务后删除临时文件。
     */
    private void doAsyncFileWrite(ExportContext base, String recordId, String filename,
                                  ExportDataProvider<?> provider, int maxRows) {
        DownloadRecordService recordService = recordServiceProvider.getIfAvailable();
        ExportFileStore fileStore = fileStoreProvider.getIfAvailable();
        Path tmp = null;
        try {
            BatchExportWriter writer = resolveBatchWriter(base.format());
            if (writer == null) {
                throw new IOException("当前格式缺少分批导出实现: " + base.format());
            }

            // count 上限检查
            long total = provider.count();
            if (total > maxRows) {
                throw new IOException(I18N.msg(BaseI18nKey.EXPORT_LIMIT_EXCEEDED, maxRows));
            }

            tmp = Files.createTempFile("youyu-export-", "-" + filename);
            try (OutputStream out = Files.newOutputStream(tmp)) {
                try (BatchExportWriter.Handler handler = writer.start(base, out)) {
                    fetchAndWrite(base, provider, handler);
                    handler.finish();
                }
            }
            long size = Files.size(tmp);
            // 流式上传文件服务（传入文件 Path，避免整文件进内存），返回 fileId 写入下载记录；
            // 下载地址由下载中心凭 fileId 实时向文件服务换取，不落库 URL
            String contentType = "application/octet-stream";
            if (filename.toLowerCase().endsWith(".csv")) {
                contentType = "text/csv";
            } else if (filename.toLowerCase().endsWith(".xlsx")) {
                contentType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
            }
            // 一次调用完成「存文件 + 落 file 表 + 回写下载记录」，不留中间态
            String fileId = fileStore.store(recordId, filename, contentType, tmp, size);
            log.info("异步导出完成(已落库): id={}, fileId={}, size={}", recordId, fileId, size);
        } catch (Exception e) {
            log.error("异步导出失败: id={}", recordId, e);
            if (recordService != null) {
                String reason = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                recordService.markFail(recordId, reason);
            }
        } finally {
            // 临时文件上传后即删除，避免磁盘泄漏
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ex) {
                    log.warn("删除导出临时文件失败: id={}, file={}", recordId, tmp, ex);
                }
            }
        }
    }

    // ==================== 工具方法 ====================

    /**
     * 解析 @Export.value() 逗号分隔字段。
     */
    private List<String> parseFieldNames(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(I18N.msg(BaseI18nKey.EXPORT_VALUE_REQUIRED));
        }
        return Arrays.stream(value.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toList());
    }

    /**
     * 生成国际化表头：I18N.msg(i18nPrefix + fieldName)。
     */
    private List<String> buildHeaders(Export export, List<String> fieldNames) {
        List<String> headers = new ArrayList<>(fieldNames.size());
        for (String field : fieldNames) {
            String key = export.i18nPrefix() + field;
            headers.add(I18N.msg(key, field));
        }
        return headers;
    }

    /**
     * 解析导出行数上限：@Export.maxRows() > 0 用之，否则用全局配置。
     */
    private int resolveMaxRows(Export export) {
        long m = export.maxRows();
        return m > 0 ? (int) Math.min(m, Integer.MAX_VALUE) : (int) exportProperties.getMaxRows();
    }

    /**
     * 提取数据行（未登记 provider 的兜底路径）：兼容 Result<Page> / Result<List> / Result<Object>。
     */
    private List<?> extractRows(Object body) {
        Object data = body instanceof Result<?> r ? r.getData() : body;
	    switch (data) {
		    case null -> {
			    return List.of();
		    }
		    case PageDTO<?> page -> {
			    List<?> records = page.getRecords();
			    return records == null ? List.of() : records;
		    }
		    case List<?> list -> {
			    return list;
		    }
		    default -> {
		    }
	    }
	    return List.of(data);
    }

    /**
     * 解析导出格式：优先请求参数 exportFormat，其次 @Export.format()。
     */
    private ExportFormat resolveFormat(Export export, HttpServletRequest request) {
        ExportFormat requestFormat = ExportContextHolder.format(request);
        return requestFormat != null ? requestFormat : export.format();
    }

    /**
     * 根据格式选择一次性写入器。
     */
    private ExportWriter resolveWriter(ExportFormat format) {
        List<ExportWriter> writers = writerProvider.getIfAvailable();
        if (writers == null) {
            return null;
        }
        return writers.stream()
                .filter(w -> w.supports(format))
                .findFirst()
                .orElse(null);
    }

    /**
     * 根据格式选择分批写入器。
     * <p>
     * 实现类为无状态工厂（单例并发复用安全），每次 {@code start()} 产出独立会话 Handler。
     */
    private BatchExportWriter resolveBatchWriter(ExportFormat format) {
        List<BatchExportWriter> writers = batchWriterProvider.getIfAvailable();
        if (writers == null) {
            return null;
        }
        return writers.stream()
                .filter(w -> w.supports(format))
                .findFirst()
                .orElse(null);
    }

    private HttpServletRequest nativeRequest(ServerHttpRequest request) {
        return request instanceof ServletServerHttpRequest s ? s.getServletRequest() : null;
    }

    private HttpServletResponse nativeResponse(ServerHttpResponse response) {
        return response instanceof ServletServerHttpResponse s ? s.getServletResponse() : null;
    }

    /** 输出流提供者（同步走响应流，异步走本地文件流）。 */
    @FunctionalInterface
    private interface OutputSource {
        OutputStream open() throws IOException;
    }

    /** 导出超上限异常：由 advice 转为 Result.error 返回。 */
    private static class ExportLimitExceededException extends RuntimeException {
        ExportLimitExceededException(String message) {
            super(message);
        }
    }
}
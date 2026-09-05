package com.youyu.framework.export.interceptor;

import com.youyu.framework.export.annotation.ExportFormat;
import com.youyu.framework.export.provider.ExportDataProvider;
import jakarta.servlet.http.HttpServletRequest;

/**
 * 导出请求上下文持有器。
 * <p>
 * 将导出意图/数据源信息挂在 HttpServletRequest 上（而非 ThreadLocal，避免异步/线程池下丢失与泄漏），
 * 供业务方法判断"当前是否为导出请求"，并登记取数数据源（{@link ExportDataProvider}）。
 */
public final class ExportContextHolder {

    /** 导出意图在 request attribute 中的 key */
    public static final String ATTR = "youyu.export.request";

    /** 导出数据源在 request attribute 中的 key */
    public static final String PROVIDER_ATTR = "youyu.export.provider";

    private ExportContextHolder() {
    }

    /**
     * 判断当前请求是否为导出请求（前端传了 export=1）。
     */
    public static boolean isExportRequest(HttpServletRequest request) {
        ExportRequestInfo info = get(request);
        return info != null && info.isExport();
    }

    /**
     * 判断当前请求是否为异步导出请求（export=1 且 async=1）。
     */
    public static boolean isAsyncExportRequest(HttpServletRequest request) {
        ExportRequestInfo info = get(request);
        return info != null && info.isExport() && info.isAsync();
    }

    /**
     * 获取导出意图信息。
     */
    public static ExportRequestInfo get(HttpServletRequest request) {
        return request == null ? null : (ExportRequestInfo) request.getAttribute(ATTR);
    }

    /**
     * 设置导出意图信息。
     */
    public static void set(HttpServletRequest request, ExportRequestInfo info) {
        request.setAttribute(ATTR, info);
    }

    /**
     * 便捷：读取导出格式（可能为 null）。
     */
    public static ExportFormat format(HttpServletRequest request) {
        ExportRequestInfo info = get(request);
        return info == null ? null : info.getFormat();
    }

    /**
     * 登记导出数据源。
     * <p>
     * 业务在导出请求下调用本方法登记取数 provider 后，框架代管 count 上限检查 + 分批取数；
     * 不登记则退化为全量查询。
     *
     * @param provider 取数数据源
     */
    public static void setProvider(HttpServletRequest request, ExportDataProvider<?> provider) {
        request.setAttribute(PROVIDER_ATTR, provider);
    }

    /**
     * 获取导出数据源（可能为 null）。
     */
    public static ExportDataProvider<?> getProvider(HttpServletRequest request) {
        return request == null ? null : (ExportDataProvider<?>) request.getAttribute(PROVIDER_ATTR);
    }
}

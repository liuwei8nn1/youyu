package com.youyu.framework.export.interceptor;

import com.youyu.framework.export.annotation.ExportFormat;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 导出请求识别拦截器。
 * <p>
 * 在 Controller 方法执行前（preHandle）解析请求参数：
 * <ul>
 *   <li>{@code export=1}：标记为导出请求</li>
 *   <li>{@code async=1}：标记为异步导出（若同时 export=1）</li>
 *   <li>{@code exportFormat=csv|xlsx}：显式指定导出格式（可选，默认以 @Export 注解为准）</li>
 * </ul>
 * 解析结果放入 request attribute（{@link ExportContextHolder}），供业务方法做全量查询、
 * 以及 {@code ExportResponseBodyAdvice} 做实际导出。
 */
@Slf4j
public class ExportInterceptor implements HandlerInterceptor {

    /** 请求参数：是否导出 */
    public static final String PARAM_EXPORT = "export";
    /** 请求参数：是否异步导出 */
    public static final String PARAM_ASYNC = "async";
    /** 请求参数：导出格式 */
    public static final String PARAM_FORMAT = "exportFormat";

    @Override
    public boolean preHandle(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response, @NonNull Object handler) {
        // 仅处理 Controller 方法（排除静态资源等）
        if (!(handler instanceof HandlerMethod)) {
            return true;
        }
        if (request.getAttribute(ExportContextHolder.ATTR) != null) {
            return true;
        }

        boolean export = "1".equals(request.getParameter(PARAM_EXPORT)) || "true".equalsIgnoreCase(request.getParameter(PARAM_EXPORT));
        boolean async = "1".equals(request.getParameter(PARAM_ASYNC)) || "true".equalsIgnoreCase(request.getParameter(PARAM_ASYNC));

        ExportRequestInfo info = new ExportRequestInfo(export, async);
        String formatParam = request.getParameter(PARAM_FORMAT);
        if (formatParam != null && !formatParam.isBlank()) {
            try {
                info.setFormat(ExportFormat.valueOf(formatParam.trim().toUpperCase()));
            } catch (IllegalArgumentException e) {
                log.warn("无法识别的导出格式: {}, 忽略", formatParam);
            }
        }
        ExportContextHolder.set(request, info);
        return true;
    }
}

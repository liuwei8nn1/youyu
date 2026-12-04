package com.youyu.framework.web.request;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Locale;

import com.youyu.common.util.CollectionUtil;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 请求体缓存过滤器
 * <p>
 * 在请求入口处一次性把请求体读成字节数组并包装成可重复读的请求
 * （{@link CachedBodyHttpServletRequest}），供下游共用同一份缓存：
 * <ul>
 * <li>{@code RequestDigestFilter} 摘要校验：直接读缓存比对，不再自己读流</li>
 * <li>请求日志 body 输出：从包装器读缓存，不会把原始流读空</li>
 * <li>业务侧 {@code @RequestBody}：任意重复读取</li>
 * </ul>
 * <p>
 * <b>按需包装</b>：摘要校验与 body 日志至少一个开启时才工作，两者都关时直接放行，
 * 内存行为与没有本过滤器完全一致。
 * <p>
 * <b>超限策略</b>（主 413 口径在 ng / 网关按 Content-Length 拦截，本过滤器只做兜底）：
 * <ul>
 * <li>Content-Length 已知超限：不读流、不缓存，打 warn 日志后直接放行——
 * 代价只是「不验摘要、不输出 body 日志」，不因缓存逻辑本身拒绝请求</li>
 * <li>读取中超限（chunked 或谎报 Content-Length）：停读、打 warn 日志、放行——
 * 不拦截业务，残缺 body 由下游 JSON 解析自然报错；请求日志据此输出
 * {@code [BODY TOO LARGE]} 占位</li>
 * </ul>
 * <p>
 * 表单（form-urlencoded）不缓存：body 由容器解析成参数 Map（可重复获取），
 * 摘要走参数规范化、日志走参数输出，原始字节没有用途。
 * <p>
 * 由 {@code RequestBodyAutoConfiguration} 自动注册，最高优先级（早于任何读取请求体的组件）。
 */
@Slf4j
public class RequestBodyCacheFilter extends OncePerRequestFilter {

    /**
     * 请求属性：body 超限被跳过缓存。请求日志据此输出 {@code [BODY TOO LARGE]} 占位。
     */
    public static final String TOO_LARGE_ATTRIBUTE = RequestBodyCacheFilter.class.getName() + ".tooLarge";

    /**
     * 上传通道：body 就是文件本体，缓存没有意义且必然打穿内存上限。
     * <p>
     * <b>写死，不走配置</b>：这是结构性约束而非运维参数——{@code skip-paths} 漏配
     * 会让所有文件上传被读进堆，属于「配置忘了就炸」。
     * <p>
     * 精确匹配而非前缀匹配：只有这几个端点是文件本体通道，避免误放行
     * 恰好同前缀的业务接口。新增分片上传端点时在此追加。
     */
    private static final List<String> UPLOAD_PATHS = List.of(
            "/file/put", "/api/basics/file/put");

    private final RequestBodyProperties properties;

    /** 摘要校验开关（与 body 日志开关共同决定是否缓存） */
    private final boolean digestEnabled;

    /** body 日志开关 */
    private final boolean bodyLogEnabled;

    /** 预转小写、过滤空白的跳过 Content-Type 前缀，避免每个请求重复 toLowerCase */
    private final List<String> skipContentTypesLower;

    public RequestBodyCacheFilter(RequestBodyProperties properties,
                                  boolean digestEnabled, boolean bodyLogEnabled) {
        this.properties = properties;
        this.digestEnabled = digestEnabled;
        this.bodyLogEnabled = bodyLogEnabled;
        this.skipContentTypesLower = CollectionUtil.filterAndMap(
                properties.getSkipContentTypes(),
                p -> p != null && !p.isBlank(),
                p -> p.toLowerCase(Locale.ROOT));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        // 摘要校验与 body 日志都关闭时，本过滤器不参与任何请求处理
        if (!digestEnabled && !bodyLogEnabled) {
            chain.doFilter(request, response);
            return;
        }

        String path = request.getRequestURI();
        String contentType = request.getContentType();

        // 表单：容器解析参数即可（摘要走参数规范化、日志走参数输出），body 字节无需缓存
        if (isFormUrlEncoded(contentType)
                || isUploadPath(path)
                || shouldSkip(path, contentType)) {
            chain.doFilter(request, response);
            return;
        }

        if (hasNoRequestBody(request)) {
            chain.doFilter(request, response);
            return;
        }

        long maxBytes = properties.getMaxSize();
        if (request.getContentLengthLong() > maxBytes) {
            // Content-Length 已知超限：不读流、不缓存，放行让 ng/网关按它们的口径拒
            log.warn("请求体超过缓存上限，跳过缓存与摘要校验: path={}, length={}, limit={}B",
                    path, request.getContentLengthLong(), maxBytes);
            request.setAttribute(TOO_LARGE_ATTRIBUTE, Boolean.TRUE);
            chain.doFilter(request, response);
            return;
        }

        byte[] body;
        try {
            body = readBody(request.getInputStream(), maxBytes);
        } catch (BodyTooLargeException e) {
            // 超限（chunked 或谎报 Content-Length）：不缓存、不打断业务——
            // 放行让请求按 Spring 默认方式继续走，残缺 body 由下游 JSON 解析自然报错
            log.warn("请求体读取超过缓存上限，跳过缓存与摘要校验: path={}, limit={}B", path, maxBytes);
            request.setAttribute(TOO_LARGE_ATTRIBUTE, Boolean.TRUE);
            chain.doFilter(request, response);
            return;
        }

        chain.doFilter(new CachedBodyHttpServletRequest(request, body), response);
    }

    /**
     * 是否内部接口：{@code /internal/**} 是 Feign 服务间调用专用（不对网关暴露）。
     * <p>
     * 摘要校验跳过内部请求（Feign 不带摘要头）；body 缓存不跳过——内网 JSON 请求体小，
     * 缓存后请求日志在排查服务间调用问题时同样能看到 body。
     * <p>
     * 只匹配以 {@code /internal/} 或 {@code /api/internal/} 开头的路径段，
     * 避免把业务路径中恰好叫 {@code internal} 的片段（如 {@code /api/product/internal}）误判为内部接口。
     */
    public static boolean isInternalPath(String path) {
        if (path == null) {
            return false;
        }
        String normalized = path.endsWith("/") ? path : path + "/";
        return normalized.startsWith("/internal/") || normalized.startsWith("/api/internal/");
    }

    /**
     * 是否文件本体上传通道：这类请求不缓存 body。
     * 原因见 {@link #UPLOAD_PATHS} 的说明。
     */
    public static boolean isUploadPath(String path) {
        if (path == null) {
            return false;
        }
        String normalized = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
        return UPLOAD_PATHS.contains(normalized);
    }

    /**
     * 是否为 form-urlencoded 请求
     */
    public static boolean isFormUrlEncoded(String contentType) {
        return contentType != null
                && contentType.toLowerCase(Locale.ROOT).startsWith("application/x-www-form-urlencoded");
    }

    /**
     * 请求是否确定没有 body。
     * <p>
     * Content-Length 为 0 一定是空 body；Content-Length 缺失（-1）时，GET/HEAD/OPTIONS/TRACE
     * 按无 body 处理，POST/PUT/PATCH 等保守地认为可能有 body。
     */
    private boolean hasNoRequestBody(HttpServletRequest request) {
        long contentLength = request.getContentLengthLong();
        if (contentLength >= 0) {
            return contentLength == 0;
        }
        // 长度未知：只有分块传输才可能真的有 body。
        // 不能按「方法白名单」判断 —— DELETE 等无 body 的请求既没有 Content-Length
        // 也没有 Transfer-Encoding，按方法判断会把它们误判成「有 body」。
        String transferEncoding = request.getHeader(HttpHeaders.TRANSFER_ENCODING);
        return transferEncoding == null || transferEncoding.isBlank();
    }

    /**
     * 是否跳过缓存：显式配置的路径与 Content-Type 前缀
     */
    private boolean shouldSkip(String path, String contentType) {
        List<String> skipPaths = properties.getSkipPaths();
        if (skipPaths != null) {
            for (String prefix : skipPaths) {
                if (prefix != null && !prefix.isBlank() && path.startsWith(prefix)) {
                    return true;
                }
            }
        }
        if (contentType != null && !skipContentTypesLower.isEmpty()) {
            String contentTypeLower = contentType.toLowerCase(Locale.ROOT);
            for (String prefix : skipContentTypesLower) {
                if (contentTypeLower.startsWith(prefix)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 读取请求体，超过上限立即中断，避免超大报文占满堆内存
     */
    private byte[] readBody(InputStream inputStream, long maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(1024);
        byte[] buffer = new byte[8192];
        long total = 0;
        int read;
        while ((read = inputStream.read(buffer)) != -1) {
            total += read;
            if (total > maxBytes) {
                throw new BodyTooLargeException();
            }
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    /**
     * 请求体超限的内部异常，不向外暴露
     */
    private static class BodyTooLargeException extends IOException {
        BodyTooLargeException() {
            super("request body exceeds cache limit");
        }
    }
}

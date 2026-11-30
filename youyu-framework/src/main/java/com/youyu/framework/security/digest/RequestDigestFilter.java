package com.youyu.framework.security.digest;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.i18n.I18N;
import com.youyu.common.model.Result;
import com.youyu.common.util.CollectionUtil;
import com.youyu.common.util.JsonUtil;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 请求摘要校验过滤器（业务服务侧）
 * <p>
 * 网关只验签、不读请求体，请求体的完整性由业务服务复核。客户端统一携带：
 * <pre>
 * YY-Digest: sha-256=:BASE64:        // JSON 等原始 body
 * YY-Digest: sha-256-form=:BASE64:   // form-urlencoded 参数
 * </pre>
 * 网关把该 Header 纳入签名字符串；本过滤器按 Content-Type 重算对应摘要并比对，不一致返回 400。
 * <p>
 * 原始 body 走 {@link RequestDigest}，表单走 {@link ParamDigest}：
 * 前者缓存字节数组后继续走 {@code @RequestBody}，后者交给容器解析参数、不包装请求。
 * 校验不需要任何密钥，配置里也没有 secret，只有开关和边界参数。
 * <p>
 * 由 {@code RequestDigestAutoConfiguration} 自动注册，默认开启；可通过
 * {@code app.request-digest.enabled=false} 关闭。
 */
@Slf4j
public class RequestDigestFilter extends OncePerRequestFilter {

    private static final String ERROR_CODE_MISMATCH = "DIGEST_ERROR";
    private static final String ERROR_CODE_REQUIRED = "DIGEST_REQUIRED";
    private static final String ERROR_CODE_TOO_LARGE = "DIGEST_TOO_LARGE";

    /**
     * 上传通道：body 就是文件本体，摘要校验没有对应的威胁可防，且必然打穿内存上限。
     * <p>
     * <b>写死，不走配置</b>：这是结构性约束而非运维参数——{@code skip-paths} 漏配
     * 会让所有文件上传直接 413，属于「配置忘了就炸」。与 {@link #isInternalPath} 同一原则。
     * <p>
     * 精确匹配而非前缀匹配：只有这几个端点是文件本体通道，避免误放行
     * 恰好同前缀的业务接口。新增分片上传端点时在此追加。
     */
    private static final List<String> UPLOAD_PATHS = List.of(
            "/file/put", "/api/basics/file/put");

    private final RequestDigestProperties properties;

    /** 预转小写、过滤空白的跳过 Content-Type 前缀，避免每个请求重复 toLowerCase */
    private final List<String> skipContentTypesLower;

    public RequestDigestFilter(RequestDigestProperties properties) {
        this.properties = properties;
        this.skipContentTypesLower = CollectionUtil.filterAndMap(
                properties.getSkipContentTypes(),
                p -> p != null && !p.isBlank(),
                p -> p.toLowerCase(Locale.ROOT));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        // 本地调试或未开启时直接放行
        if (!properties.isEnabled()) {
            chain.doFilter(request, response);
            return;
        }

        String path = request.getRequestURI();
        if (isInternalPath(path) || isUploadPath(path) || shouldSkip(path, request.getContentType())) {
            chain.doFilter(request, response);
            return;
        }

        String digest = request.getHeader(properties.getHeaderName());

        // 表单 body 由容器解析成参数 Map，原始字节不再可用，改用参数规范化摘要
        if (isFormUrlEncoded(request.getContentType())) {
            validateFormParams(request, response, chain, path, digest);
            return;
        }

        if (digest == null || digest.isBlank()) {
            // 无请求体的请求没有可校验的内容；required=true 只对真正带 body 的请求生效，
            // GET/HEAD/OPTIONS/TRACE 即使没有 Content-Length 也不应被误杀
            if (!properties.isRequired() || hasNoRequestBody(request)) {
                chain.doFilter(request, response);
                return;
            }
            log.warn("请求缺少摘要: path={}, ip={}", path, request.getRemoteAddr());
            writeError(response, HttpStatus.BAD_REQUEST, ERROR_CODE_REQUIRED,
                    I18N.msg(BaseI18nKey.DIGEST_REQUIRED));
            return;
        }

        byte[] body;
        try {
            body = readBody(request.getInputStream(), properties.getMaxBodyBytes());
        } catch (BodyTooLargeException e) {
            log.warn("请求体超过摘要校验上限，拒绝处理: path={}, limit={}B", path, properties.getMaxBodyBytes());
            writeError(response, HttpStatus.PAYLOAD_TOO_LARGE, ERROR_CODE_TOO_LARGE,
                    I18N.msg(BaseI18nKey.DIGEST_BODY_TOO_LARGE));
            return;
        }

        if (!RequestDigest.matches(digest, body)) {
            // 只记录摘要值，不记录请求体，避免把敏感参数写进日志
            log.warn("请求摘要校验失败: path={}, size={}B, declared={}, actual={}",
                    path, body.length, digest, RequestDigest.compute(body));
            writeError(response, HttpStatus.BAD_REQUEST, ERROR_CODE_MISMATCH,
                    I18N.msg(BaseI18nKey.DIGEST_MISMATCH));
            return;
        }

        // 校验通过后用可重复读取的包装器继续走后续链路
        chain.doFilter(new CachedBodyHttpServletRequest(request, body), response);
    }

    /**
     * 表单参数摘要校验
     * <p>
     * 调用 {@code getParameterMap()} 让容器解析并缓存参数，后续 {@code @RequestParam}
     * 直接使用缓存，业务侧行为不变；这里不包装请求，也不读取原始流。
     */
    private void validateFormParams(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain, String path, String declared) throws IOException, ServletException {
        if (declared == null || declared.isBlank()) {
            if (!properties.isRequired() || hasNoRequestBody(request)) {
                chain.doFilter(request, response);
                return;
            }
            log.warn("表单请求缺少摘要: path={}, ip={}", path, request.getRemoteAddr());
            writeError(response, HttpStatus.BAD_REQUEST, ERROR_CODE_REQUIRED,
                    I18N.msg(BaseI18nKey.DIGEST_REQUIRED));
            return;
        }

        // 表单参数摘要固定 UTF-8；在 Tomcat 解析 body 之前显式设置，避免与 CharacterEncodingFilter
        // 的顺序不确定时，非 ASCII 表单值被按平台默认编码解析导致摘要失配
        request.setCharacterEncoding(StandardCharsets.UTF_8.name());
        Map<String, String[]> params = request.getParameterMap();
        if (!ParamDigest.matches(declared, params)) {
            log.warn("表单参数摘要校验失败: path={}, params={}, declared={}, actual={}",
                    path, params.size(), declared, ParamDigest.compute(params));
            writeError(response, HttpStatus.BAD_REQUEST, ERROR_CODE_MISMATCH,
                    I18N.msg(BaseI18nKey.DIGEST_MISMATCH));
            return;
        }

        chain.doFilter(request, response);
    }

    /**
     * 是否为 form-urlencoded 请求
     */
    private boolean isFormUrlEncoded(String contentType) {
        return contentType != null
                && contentType.toLowerCase(Locale.ROOT).startsWith("application/x-www-form-urlencoded");
    }

    /**
     * 请求是否确定没有 body。
     * <p>
     * Content-Length 为 0 一定是空 body；Content-Length 缺失（-1）时，GET/HEAD/OPTIONS/TRACE
     * 按无 body 处理，POST/PUT/PATCH 等保守地认为可能有 body，避免放宽校验。
     */
    private boolean hasNoRequestBody(HttpServletRequest request) {
        long contentLength = request.getContentLengthLong();
        if (contentLength >= 0) {
            // 有明确长度：0 就是没 body
            return contentLength == 0;
        }
        // 长度未知：只有分块传输才可能真的有 body。
        // 不能按「方法白名单」判断 —— DELETE 等无 body 的请求既没有 Content-Length
        // 也没有 Transfer-Encoding，按方法判断会把它们误判成「有 body」，
        // 而客户端对无 body 请求本来就不会带 YY-Digest，结果必然 400。
        String transferEncoding = request.getHeader(HttpHeaders.TRANSFER_ENCODING);
        return transferEncoding == null || transferEncoding.isBlank();
    }

    /**
     * 是否内部接口：Feign 服务间调用不会携带 YY-Digest，
     * 且 {@code /internal/**} 本来就不对网关暴露，这里直接跳过，避免
     * {@code required=true} 时把内部调用全部拦掉。
     * <p>
     * 只匹配以 {@code /internal/} 或 {@code /api/internal/} 开头的路径段，
     * 避免把业务路径中恰好叫 {@code internal} 的片段（如 {@code /api/product/internal}）误判为内部接口。
     */
    private boolean isInternalPath(String path) {
        if (path == null) {
            return false;
        }
        String normalized = path.endsWith("/") ? path : path + "/";
        return normalized.startsWith("/internal/") || normalized.startsWith("/api/internal/");
    }

    /**
     * 是否文件本体上传通道：这类请求不算摘要。
     * <p>
     * 与 {@link #isInternalPath} 一样是硬编码的结构性判断，不依赖配置——
     * 原因见 {@link #UPLOAD_PATHS} 的说明。
     */
    private boolean isUploadPath(String path) {
        if (path == null) {
            return false;
        }
        String normalized = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
        return UPLOAD_PATHS.contains(normalized);
    }

    /**
     * 是否跳过校验：上传类请求和显式配置的路径不校验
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
     * 输出统一错误响应
     */
    private void writeError(HttpServletResponse response, HttpStatus status, String code, String message)
            throws IOException {
        response.setStatus(status.value());
        response.setContentType("application/json;charset=UTF-8");
        Result<Void> body = Result.error(code, message);
        response.getWriter().write(JsonUtil.toJson(body));
    }

    /**
     * 请求体超限的内部异常，不向外暴露
     */
    private static class BodyTooLargeException extends IOException {
        BodyTooLargeException() {
            super("request body exceeds request-digest limit");
        }
    }
}

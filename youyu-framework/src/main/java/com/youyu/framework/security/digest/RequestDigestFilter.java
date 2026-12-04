package com.youyu.framework.security.digest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.i18n.I18N;
import com.youyu.common.model.Result;
import com.youyu.common.util.JsonUtil;
import com.youyu.framework.web.request.CachedBodyHttpServletRequest;
import com.youyu.framework.web.request.RequestBodyCacheFilter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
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
 * 摘要头固定为 {@code YY-Digest}（网关签名串写死此头，不可配置）。
 * <p>
 * 本过滤器<b>不读请求流</b>：原始 body 的读取与缓存由
 * {@link RequestBodyCacheFilter}（更高优先级）完成，这里只做比对——
 * 读到的是 {@link CachedBodyHttpServletRequest} 包装后的缓存，读流与缓存职责分离。
 * 表单走 {@link ParamDigest} 参数规范化摘要：body 由容器解析成参数 Map，不经 body 缓存。
 * <p>
 * 校验不需要任何密钥，配置里也没有 secret，只有开关。
 * 由 {@code RequestDigestAutoConfiguration} 自动注册，默认开启；
 * 可通过 {@code youyu.request-digest.enabled=false} 关闭。
 * <p>
 * 跳过规则：{@code /internal/**}（Feign 不带摘要）、文件上传通道、以及所有被
 * {@code RequestBodyCacheFilter} 跳过缓存的请求（multipart、skip-paths、无 body、超限——
 * 这些请求到达本过滤器时不是包装器，直接放行）。
 */
@Slf4j
public class RequestDigestFilter extends OncePerRequestFilter {

    /** 摘要头固定值：网关签名串写死此头，改名字两端必须同步，不做配置 */
    private static final String DIGEST_HEADER = "YY-Digest";

    private static final String ERROR_CODE_MISMATCH = "DIGEST_ERROR";
    private static final String ERROR_CODE_REQUIRED = "DIGEST_REQUIRED";

    private final RequestDigestProperties properties;

    public RequestDigestFilter(RequestDigestProperties properties) {
        this.properties = properties;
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

        // 内部接口与上传通道：Feign 不带摘要头、文件本体的摘要没有可防的威胁（最高优先级判断）
        if (RequestBodyCacheFilter.isInternalPath(path) || RequestBodyCacheFilter.isUploadPath(path)) {
            chain.doFilter(request, response);
            return;
        }

        // 表单 body 由容器解析成参数 Map，原始字节不再可用，改用参数规范化摘要
        if (RequestBodyCacheFilter.isFormUrlEncoded(request.getContentType())) {
            validateFormParams(request, response, chain, path);
            return;
        }

        // 只校验被缓存过的请求。未包装说明被 RequestBodyCacheFilter 跳过：
        // multipart、skip-paths、无 body、超限（超限已在缓存过滤器打 warn 日志）
        if (!(request instanceof CachedBodyHttpServletRequest cached)) {
            chain.doFilter(request, response);
            return;
        }

        String digest = request.getHeader(DIGEST_HEADER);
        if (digest == null || digest.isBlank()) {
            // 到这里的一定是有 body 的请求（无 body 不会被包装），
            // 开了摘要校验就是必验，缺头直接拒绝
            log.warn("请求缺少摘要: path={}, ip={}", path, request.getRemoteAddr());
            writeError(response, HttpStatus.BAD_REQUEST, ERROR_CODE_REQUIRED,
                    I18N.msg(BaseI18nKey.DIGEST_REQUIRED));
            return;
        }

        if (!RequestDigest.matches(digest, cached.getCachedBody())) {
            // 只记录摘要值，不记录请求体，避免把敏感参数写进日志
            log.warn("请求摘要校验失败: path={}, size={}B, declared={}, actual={}",
                    path, cached.getCachedBody().length, digest, RequestDigest.compute(cached.getCachedBody()));
            writeError(response, HttpStatus.BAD_REQUEST, ERROR_CODE_MISMATCH,
                    I18N.msg(BaseI18nKey.DIGEST_MISMATCH));
            return;
        }

        // 请求已是缓存包装器，直接继续后续链路
        chain.doFilter(request, response);
    }

    /**
     * 表单参数摘要校验
     * <p>
     * 调用 {@code getParameterMap()} 让容器解析并缓存参数，后续 {@code @RequestParam}
     * 直接使用缓存，业务侧行为不变；这里不包装请求，也不读取原始流。
     */
    private void validateFormParams(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain, String path) throws IOException, ServletException {
        String declared = request.getHeader(DIGEST_HEADER);
        if (declared == null || declared.isBlank()) {
            if (hasNoRequestBody(request)) {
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
     * 请求是否确定没有 body。
     * <p>
     * Content-Length 为 0 一定是空 body；Content-Length 缺失（-1）时，GET/HEAD/OPTIONS/TRACE
     * 按无 body 处理，POST/PUT/PATCH 等保守地认为可能有 body，避免放宽校验。
     */
    private boolean hasNoRequestBody(HttpServletRequest request) {
        long contentLength = request.getContentLengthLong();
        if (contentLength >= 0) {
            return contentLength == 0;
        }
        // 长度未知：只有分块传输才可能真的有 body。
        // 不能按「方法白名单」判断 —— DELETE 等无 body 的请求既没有 Content-Length
        // 也没有 Transfer-Encoding，按方法判断会把它们误判成「有 body」，
        // 而客户端对无 body 请求本来就不会带 YY-Digest，结果必然 400。
        String transferEncoding = request.getHeader("Transfer-Encoding");
        return transferEncoding == null || transferEncoding.isBlank();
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
}

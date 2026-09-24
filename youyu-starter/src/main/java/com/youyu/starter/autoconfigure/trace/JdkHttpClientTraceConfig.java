package com.youyu.starter.autoconfigure.trace;

import com.youyu.framework.context.*;
import com.youyu.framework.context.web.util.TraceIdGenerator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;
import java.net.Authenticator;
import java.net.CookieHandler;
import java.net.ProxySelector;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;

/**
 * JDK HttpClient 配置（含 TraceId 自动传递）
 * <p>
 * 职责：
 * 1. 提供预配置的 {@link HttpClient} Bean（连接超时、线程安全、全局复用）
 * 2. Bean 已包装 Trace 逻辑：所有 send/sendAsync 自动携带根 TraceId 和用户上下文
 * 3. 同时提供 {@link #fillInfo2Headers(HttpRequest.Builder)} 静态工具方法兜底
 * <p>
 * 使用示例（自动注入，无需手动加 TraceId）：
 * <pre>{@code
 * @Resource
 * private HttpClient httpClient;
 *
 * HttpRequest request = HttpRequest.newBuilder(URI.create(url))
 *     .header("Content-Type", "application/json")
 *     .POST(HttpRequest.BodyPublishers.ofString(json))
 *     .build();
 * // send 时自动注入 TraceId 和用户上下文
 * HttpResponse<String> resp = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
 * }</pre>
 * <p>
 * 链路追踪规则：
 * - 从 MDC 获取当前完整 TraceId（rootTraceId-spanId），解析出根 TraceId
 * - 只传递根 TraceId 给下游，下游服务自行生成 spanId
 * - 若上下文丢失（异步线程），自动生成新根 TraceId 传给下游
 */
@Slf4j
@Configuration
@ConditionalOnClass(HttpClient.class)
public class JdkHttpClientTraceConfig {

    static final int DEFAULT_CONNECT_TIMEOUT_SECONDS = 10;

    static final int DEFAULT_REQUEST_TIMEOUT_SECONDS = 30;

    /**
     * 提供全局复用的 HttpClient Bean（已包装 TraceId 自动注入）
     * <p>
     * JDK HttpClient 是线程安全的，建议全局复用而非每次创建
     */
    @Bean
    public HttpClient jdkHttpClient() {
        log.info("===========>>>>>>> JDK HttpClient 已配置（超时：连接{}s / 请求{}s，自动传递 TraceId）",
                DEFAULT_CONNECT_TIMEOUT_SECONDS, DEFAULT_REQUEST_TIMEOUT_SECONDS);
        return new TraceHttpClient(HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(DEFAULT_CONNECT_TIMEOUT_SECONDS))
                .build());
    }

    /**
     * 向 HttpRequest.Builder 自动添加 TraceId 和用户上下文请求头
     * <p>
     * 调用时机：在 {@link HttpRequest.Builder#build()} 之前调用
     * <p>
     * 说明：正常情况下注入 HttpClient Bean 即可自动注入 TraceId，
     * 此静态方法作为兜底场景（自行 new HttpClient.newBuilder() 的情况）
     *
     * @param builder HttpRequest.Builder
     * @return 同一个 builder（链式调用）
     */
    public static HttpRequest.Builder fillInfo2Headers(HttpRequest.Builder builder) {
        final String fullTraceId = TraceIdGenerator.getCurFullTraceId();
        if (fullTraceId != null && !fullTraceId.isEmpty()) {
            final String rootTraceId = TraceIdGenerator.parseRootTraceId(fullTraceId);
            builder.header(TraceIdGenerator.ROOT_TRACE_ID_HEADER, rootTraceId);
        } else {
            final String rootTraceId = TraceIdGenerator.genRootTraceId();
            builder.header(TraceIdGenerator.ROOT_TRACE_ID_HEADER, rootTraceId);
            log.warn("JDK HttpClient 调用上下文丢失，已生成新根 TraceId: {}", rootTraceId);
        }

        addUserInfoHeaders(builder);
        return builder;
    }

    /** 向请求添加用户上下文信息（如果存在） */
    private static void addUserInfoHeaders(HttpRequest.Builder builder) {
        UserContextHolder.fillUserInfo2Header(pair -> builder.header(pair.getKey(), pair.getValue()));
    }

    // ==================== HttpClient 包装：send/sendAsync 自动注入 TraceId ====================

    /**
     * HttpClient 包装类：拦截 send / sendAsync，自动注入 TraceId + 用户上下文
     * <p>
     * 注意：HttpRequest 是不可变对象，发送前复制原请求的 URI、method、headers、bodyPublisher、
     * timeout、expectContinue 到新 Builder，再追加 TraceId header
     */
    static class TraceHttpClient extends HttpClient {
        private final HttpClient delegate;

        TraceHttpClient(HttpClient delegate) {
            this.delegate = delegate;
        }

        @Override
        public <T> HttpResponse<T> send(HttpRequest request,
                                         HttpResponse.BodyHandler<T> responseBodyHandler)
                throws IOException, InterruptedException {
            return delegate.send(enhance(request), responseBodyHandler);
        }

        @Override
        public <T> CompletableFuture<HttpResponse<T>> sendAsync(HttpRequest request,
                                                                HttpResponse.BodyHandler<T> responseBodyHandler) {
            return delegate.sendAsync(enhance(request), responseBodyHandler);
        }

        @Override
        public <T> CompletableFuture<HttpResponse<T>> sendAsync(HttpRequest request,
                                                                HttpResponse.BodyHandler<T> responseBodyHandler,
                                                                HttpResponse.PushPromiseHandler<T> pushPromiseHandler) {
            return delegate.sendAsync(enhance(request), responseBodyHandler, pushPromiseHandler);
        }

        @Override
        public WebSocket.Builder newWebSocketBuilder() {
            return delegate.newWebSocketBuilder();
        }

        @Override public Optional<Duration> connectTimeout()                       { return delegate.connectTimeout(); }
        @Override public Redirect followRedirects()                               { return delegate.followRedirects(); }
        @Override public Optional<ProxySelector> proxy()                         { return delegate.proxy(); }
        @Override public Optional<CookieHandler> cookieHandler()                  { return delegate.cookieHandler(); }
        @Override public SSLContext sslContext()                                  { return delegate.sslContext(); }
        @Override public SSLParameters sslParameters()                            { return delegate.sslParameters(); }
        @Override public Optional<Authenticator> authenticator()                  { return delegate.authenticator(); }
        @Override public Version version()                                        { return delegate.version(); }
        @Override public Optional<Executor> executor()                            { return delegate.executor(); }

        /** 复制 HttpRequest 并注入 TraceId + 用户上下文 header */
        private HttpRequest enhance(HttpRequest request) {
            HttpRequest.Builder builder = HttpRequest.newBuilder(request.uri());

            builder.method(request.method(), request.bodyPublisher().orElse(HttpRequest.BodyPublishers.noBody()));

            request.timeout().ifPresent(builder::timeout);
            builder.expectContinue(request.expectContinue());

            HttpHeaders originalHeaders = request.headers();
            for (Map.Entry<String, List<String>> entry : originalHeaders.map().entrySet()) {
                for (String value : entry.getValue()) {
                    builder.header(entry.getKey(), value);
                }
            }

            fillInfo2Headers(builder);
            return builder.build();
        }
    }
}
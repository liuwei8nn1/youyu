package com.youyu.starter.autoconfigure.trace;

import com.youyu.framework.context.*;
import com.youyu.framework.context.web.util.TraceIdGenerator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.time.Duration;

/**
 * JDK HttpClient 配置（含 TraceId 自动传递）
 * <p>
 * 职责：
 * 1. 提供预配置的 {@link HttpClient} Bean（连接超时、线程安全、全局复用）
 * 2. 提供 {@link #addTraceHeaders(HttpRequest.Builder)} 静态工具方法，
 *    在构建请求时自动从 MDC 提取根 TraceId 并设置到 X-Trace-Id 请求头
 * <p>
 * 使用示例：
 * <pre>{@code
 * HttpRequest request = JdkHttpClientTraceConfig.addTraceHeaders(
 *         HttpRequest.newBuilder(URI.create(url))
 *     )
 *     .header("Content-Type", "application/json")
 *     .POST(HttpRequest.BodyPublishers.ofString(json))
 *     .build();
 * httpClient.send(request, HttpResponse.BodyHandlers.ofString());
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
     * 提供全局复用的 HttpClient Bean
     * <p>
     * JDK HttpClient 是线程安全的，建议全局复用而非每次创建
     */
    @Bean
    public HttpClient jdkHttpClient() {
        log.info("===========>>>>>>> JDK HttpClient 已配置（超时：连接{}s / 请求{}s）",
                DEFAULT_CONNECT_TIMEOUT_SECONDS, DEFAULT_REQUEST_TIMEOUT_SECONDS);
        return HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(DEFAULT_CONNECT_TIMEOUT_SECONDS))
                .build();
    }

    /**
     * 向 HttpRequest.Builder 自动添加 TraceId 和用户上下文请求头
     * <p>
     * 调用时机：在 {@link HttpRequest.Builder#build()} 之前调用
     *
     * @param builder HttpRequest.Builder
     * @return 同一个 builder（链式调用）
     */
    public static HttpRequest.Builder addTraceHeaders(HttpRequest.Builder builder) {
        final String fullTraceId = TraceIdGenerator.getCurrentTraceId();
        if (fullTraceId != null && !fullTraceId.isEmpty()) {
            final String rootTraceId = TraceIdGenerator.parseRoot(fullTraceId);
            builder.header(TraceIdGenerator.TRACE_ID_HEADER, rootTraceId);
        } else {
            final String rootTraceId = TraceIdGenerator.generateRoot();
            builder.header(TraceIdGenerator.TRACE_ID_HEADER, rootTraceId);
            log.warn("JDK HttpClient 调用上下文丢失，已生成新根 TraceId: {}", rootTraceId);
        }

        addUserInfoHeaders(builder);
        return builder;
    }

    /**
     * 向请求添加用户上下文信息（如果存在）
     */
    private static void addUserInfoHeaders(HttpRequest.Builder builder) {
        final UserInfo userInfo = UserContextHolder.getUserInfo();

        if (userInfo.isLogin()) {
            builder.header(UserContextUtils.USER_ID_HEADER, userInfo.getUserId().toString());
            builder.header(UserContextUtils.USER_TYPE_HEADER, userInfo.getUserType().toString());
            builder.header(UserContextUtils.USER_NAME_HEADER, userInfo.getUsername());
            builder.header(UserContextUtils.USER_ROLES_HEADER, userInfo.getRoles());
            builder.header(UserContextUtils.DEVICE_ID_HEADER, userInfo.getDeviceId().toString());
        }
    }
}
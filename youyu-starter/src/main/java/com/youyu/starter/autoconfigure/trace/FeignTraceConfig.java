package com.youyu.starter.autoconfigure.trace;

import com.youyu.framework.context.*;
import com.youyu.framework.context.web.util.TraceIdGenerator;
import feign.RequestInterceptor;
import feign.RequestTemplate;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Feign 请求拦截器配置
 * <p>
 * 职责：
 * 1. 在 Feign 调用时自动传递根 TraceId（不含 SpanId）
 * 2. 传递用户上下文信息（UserId、UserType等）
 * 3. 保证分布式链路追踪的完整性
 * <p>
 * 工作原理：
 * - 当微服务A通过 Feign 调用微服务B时，此拦截器会自动执行
 * - 从 MDC 获取当前完整 TraceId，解析出根 TraceId
 * - 将根 TraceId 添加到 Yy-RootTrace-Id 请求头中
 * - 下游服务的 GlobalLogFilter 会提取根 TraceId 并生成自己的 SpanId
 */
@Slf4j
@Configuration
@ConditionalOnClass(RequestInterceptor.class)
public class FeignTraceConfig {

    @Bean
    public RequestInterceptor feignTraceInterceptor() {
        log.info("===========>>>>>>> Feign 已配置 TraceId 传递拦截器");
        return template -> {
            // 1. 获取当前线程的完整 TraceId（从 MDC，格式：rootTraceId-spanId）
            String fullTraceId = TraceIdGenerator.getCurrentFullTraceId();

            if (fullTraceId != null && !fullTraceId.isEmpty()) {
                // 2. 解析根 TraceId，只传递根给下游
                final String rootTraceId = TraceIdGenerator.parseRootTraceId(fullTraceId);
                template.header(TraceIdGenerator.ROOT_TRACE_ID_HEADER, rootTraceId);
                log.debug("Feign 调用传递根 TraceId: {} -> {}", template.method(), template.url());
            } else {
                // 3. 上下文丢失（异步线程），生成新根 TraceId传给下游
                final String rootTraceId = TraceIdGenerator.generateRootTraceId();
                template.header(TraceIdGenerator.ROOT_TRACE_ID_HEADER, rootTraceId);
                log.warn("Feign 调用上下文丢失，已生成新根 TraceId: {} {} -> {}",
                        rootTraceId, template.method(), template.url());
            }

            // 4. 传递用户上下文信息
            addUserInfoHeaders(template);
        };
    }

    /** 添加用户信息到请求头 */
    private void addUserInfoHeaders(RequestTemplate template) {
        UserContextHolder.fillUserInfo2Header(pair -> template.header(pair.getKey(), pair.getValue()));
    }
}
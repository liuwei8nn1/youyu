package com.youyu.starter.autoconfigure.trace;

import java.util.ArrayList;
import java.util.List;

import com.youyu.framework.context.*;
import com.youyu.framework.context.web.util.TraceIdGenerator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.web.client.RestTemplate;

/**
 * RestTemplate 追踪配置
 * <p>
 * 职责：
 * 1. 为 RestTemplate 添加 TraceId 传递拦截器
 * 2. 保证使用 RestTemplate 时的链路追踪完整性
 * 3. 适用于调用外部服务（非 Spring Cloud 微服务）
 * <p>
 * 工作原理：
 * - 当使用 RestTemplate 发起 HTTP 请求时，此拦截器会自动执行
 * - 从 MDC 或 UserContextHolder 获取当前 TraceId
 * - 将 TraceId 添加到 HTTP 请求头中
 * - 下游服务接收到请求后，可以提取并继续使用同一个 TraceId
 */
@Slf4j
@Configuration
@ConditionalOnClass(RestTemplate.class)
public class RestTemplateTraceConfig {

    @Bean
    public RestTemplate restTemplate() {
        final RestTemplate restTemplate = new RestTemplate();
        
        // 添加拦截器
        List<ClientHttpRequestInterceptor> interceptors = new ArrayList<>();
        interceptors.add(traceInterceptor());
        restTemplate.setInterceptors(interceptors);
        
        log.info("===========>>>>>>> RestTemplate 已配置 TraceId 传递拦截器");
        return restTemplate;
    }
    
    /**
     * 创建 TraceId 传递拦截器
     */
    @Bean
    public ClientHttpRequestInterceptor traceInterceptor() {
        return (request, body, execution) -> {
            // 1. 获取当前 TraceId（从 MDC，格式：rootTraceId-spanId）
            final String fullTraceId = TraceIdGenerator.getCurrentTraceId();
            
            if (fullTraceId != null && !fullTraceId.isEmpty()) {
                // 2. 解析根 TraceId，只传递根给下游
                final String rootTraceId = TraceIdGenerator.parseRoot(fullTraceId);
                request.getHeaders().add(TraceIdGenerator.TRACE_ID_HEADER, rootTraceId);
                log.debug("RestTemplate 调用传递根 TraceId: {} {}", 
                    request.getMethod(), request.getURI());
            } else {
                // 3. 上下文丢失（异步线程），生成新根 TraceId传给下游
                final String rootTraceId = TraceIdGenerator.generateRoot();
                request.getHeaders().add(TraceIdGenerator.TRACE_ID_HEADER, rootTraceId);
                log.warn("RestTemplate 调用上下文丢失，已生成新根 TraceId: {} {} {}", 
                    rootTraceId, request.getMethod(), request.getURI());
            }
            
            // 4. 添加用户信息
            addUserInfoHeaders(request);
            
            // 5. 执行请求
            return execution.execute(request, body);
        };
    }
    
    /**
     * 添加用户信息到请求头
     */
    private void addUserInfoHeaders(HttpRequest request) {
        final UserInfo userInfo = UserContextHolder.getUserInfo();
        if (userInfo.isLogin()) {
            request.getHeaders().add(UserContextUtils.USER_ID_HEADER, userInfo.getUserId().toString());
            request.getHeaders().add(UserContextUtils.USER_TYPE_HEADER, userInfo.getUserType().toString());
            request.getHeaders().add(UserContextUtils.USER_NAME_HEADER, userInfo.getUsername());
            request.getHeaders().add(UserContextUtils.USER_ROLES_HEADER, userInfo.getRoles());
            request.getHeaders().add(UserContextUtils.DEVICE_ID_HEADER, userInfo.getDeviceId().toString());
        }
    }
}
package com.youyu.starter.autoconfigure.web;

import com.youyu.framework.web.request.RequestBodyCacheFilter;
import com.youyu.framework.web.request.RequestBodyProperties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/**
 * 请求体缓存自动配置
 * <p>
 * 配置示例（application.yml）：
 * <pre>{@code
 * youyu:
 *   request-body:
 *     max-size: 1048576          # 缓存上限，默认 1MB
 *     skip-paths:
 *       - /api/file/upload
 *     skip-content-types:
 *       - multipart/
 * }</pre>
 * <p>
 * 缓存是否工作由两个开关共同决定：{@code youyu.request-digest.enabled}（默认 true）或
 * {@code logging.request.body.enabled}（默认 false）任一为 true。两者都关时过滤器
 * 直接放行，内存行为与未注册完全一致，因此本配置类<b>无条件注册</b>。
 */
@Configuration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableConfigurationProperties(RequestBodyProperties.class)
public class RequestBodyAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(RequestBodyCacheFilter.class)
    public RequestBodyCacheFilter requestBodyCacheFilter(
            RequestBodyProperties properties,
            @Value("${youyu.request-digest.enabled:true}") boolean digestEnabled,
            @Value("${logging.request.body.enabled:false}") boolean bodyLogEnabled) {
        return new RequestBodyCacheFilter(properties, digestEnabled, bodyLogEnabled);
    }

    /**
     * 注册过滤器：最高优先级，必须早于任何读取请求体的组件
     * （摘要校验、请求日志 body 采集、业务侧 @RequestBody）。
     */
    @Bean
    public FilterRegistrationBean<RequestBodyCacheFilter> requestBodyCacheFilterRegistration(
            RequestBodyCacheFilter filter) {
        FilterRegistrationBean<RequestBodyCacheFilter> registration = new FilterRegistrationBean<>();
        registration.setFilter(filter);
        registration.addUrlPatterns("/*");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        registration.setName("requestBodyCacheFilter");
        return registration;
    }
}

package com.youyu.starter.autoconfigure.security;

import com.youyu.framework.security.digest.RequestDigestFilter;
import com.youyu.framework.security.digest.RequestDigestProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/**
 * 请求体内容摘要校验自动配置
 * <p>
 * 配置示例（application.yml）：
 * <pre>{@code
 * youyu:
 *   request-digest:
 *     enabled: true            # 默认开启；摘要头固定 YY-Digest，开即必验
 * }</pre>
 * 关闭方式：{@code youyu.request-digest.enabled=false}，此时不会注册任何 Bean。
 * <p>
 * 摘要过滤器本身不读请求流：body 的读取与缓存由 {@code RequestBodyAutoConfiguration}
 * 注册的 {@code RequestBodyCacheFilter}（最高优先级）完成，本过滤器排在它之后。
 */
@Configuration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(prefix = "youyu.request-digest", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(RequestDigestProperties.class)
public class RequestDigestAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(RequestDigestFilter.class)
    public RequestDigestFilter requestDigestFilter(RequestDigestProperties properties) {
        return new RequestDigestFilter(properties);
    }

    /**
     * 注册过滤器：紧跟在 RequestBodyCacheFilter 之后——
     * 缓存过滤器负责读流并包装成可重复读，本过滤器只做摘要比对。
     */
    @Bean
    public FilterRegistrationBean<RequestDigestFilter> requestDigestFilterRegistration(
            RequestDigestFilter requestDigestFilter) {
        FilterRegistrationBean<RequestDigestFilter> registration = new FilterRegistrationBean<>();
        registration.setFilter(requestDigestFilter);
        registration.addUrlPatterns("/*");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 1);
        registration.setName("requestDigestFilter");
        return registration;
    }
}

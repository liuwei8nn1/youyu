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
 * app:
 *   request-digest:
 *     enabled: true            # 默认开启
 *     required: false          # 未携带摘要头时放行
 *     header-name: YY-Digest
 *     max-body-bytes: 1048576
 *     skip-paths:
 *       - /api/file/upload
 * }</pre>
 * 关闭方式：{@code app.request-digest.enabled=false}，此时不会注册任何 Bean。
 */
@Configuration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(prefix = "app.request-digest", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(RequestDigestProperties.class)
public class RequestDigestAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(RequestDigestFilter.class)
    public RequestDigestFilter requestDigestFilter(RequestDigestProperties properties) {
        return new RequestDigestFilter(properties);
    }

    /**
     * 注册过滤器
     * <p>
     * 必须早于任何读取请求体的组件（例如业务侧 @RequestBody、请求日志的 body 采集），
     * 因此使用最高优先级。
     */
    @Bean
    public FilterRegistrationBean<RequestDigestFilter> requestDigestFilterRegistration(
            RequestDigestFilter requestDigestFilter) {
        FilterRegistrationBean<RequestDigestFilter> registration = new FilterRegistrationBean<>();
        registration.setFilter(requestDigestFilter);
        registration.addUrlPatterns("/*");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        registration.setName("requestDigestFilter");
        return registration;
    }
}

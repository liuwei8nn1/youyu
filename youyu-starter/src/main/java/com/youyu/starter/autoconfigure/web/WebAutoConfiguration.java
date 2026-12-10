package com.youyu.starter.autoconfigure.web;

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

/**
 * Web 层自动配置
 * <p>
 * 职责：
 * 1. 全局异常处理
 * 2. 限流响应的状态码提升（body code 429 → HTTP 429）
 * 3. Web MVC 配置
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@Import({
		com.youyu.framework.context.web.handler.GlobalExceptionHandler.class,
		com.youyu.framework.context.web.handler.TooManyRequestsAdvice.class,
		com.youyu.framework.metrics.ApiErrorMetrics.class,
		WebMvcConfig.class
})
public class WebAutoConfiguration {
}

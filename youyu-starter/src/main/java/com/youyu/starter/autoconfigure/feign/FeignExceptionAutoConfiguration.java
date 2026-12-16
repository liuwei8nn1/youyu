package com.youyu.starter.autoconfigure.feign;

import com.youyu.starter.feign.FeignExceptionHandler;
import feign.FeignException;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;

/**
 * Feign 异常全局处理自动配置：存在 OpenFeign 时注册 {@link FeignExceptionHandler}。
 */
@AutoConfiguration
@ConditionalOnClass(FeignException.class)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class FeignExceptionAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public FeignExceptionHandler feignExceptionHandler() {
        return new FeignExceptionHandler();
    }
}
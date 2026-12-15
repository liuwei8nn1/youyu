package com.youyu.gateway.config;

import com.youyu.common.i18n.I18N;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.support.ResourceBundleMessageSource;

import java.util.Locale;

/**
 * 网关国际化配置
 * <p>
 * 用 {@link ResourceBundleMessageSource}（JDK {@code ResourceBundle}）而不是
 * {@code ReloadableResourceBundleMessageSource}：后者走 Spring 的 {@code ResourceLoader}，
 * 在 Spring Boot 4 的可执行 jar（{@code jar:nested:...!/BOOT-INF/lib/...}）里读不到
 * {@code youyu-common} 内的 {@code base*.properties}，<b>表现是所有文案静默退化成 key</b>
 * （日志里能看到「国际化文案缺失」但 key 确实存在，极难排查）。
 * 业务服务的 {@code I18nAutoConfiguration} 用的就是这个实现，两边保持一致。
 * <p>
 * 代价是不支持运行时热更新资源文件——网关文案变更本来就要重启，可以接受。
 */
@Configuration
public class GatewayI18nConfig {

    @Bean
    public MessageSource messageSource() {
        ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
        messageSource.setBasenames("base", "messages");
        messageSource.setDefaultEncoding("UTF-8");
        messageSource.setFallbackToSystemLocale(false);
        messageSource.setDefaultLocale(Locale.ENGLISH);
        // 初始化I18N工具类
        I18N.messageSource = messageSource;
        return messageSource;
    }
}
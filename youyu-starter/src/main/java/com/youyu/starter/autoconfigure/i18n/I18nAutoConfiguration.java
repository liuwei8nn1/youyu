package com.youyu.starter.autoconfigure.i18n;

import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.i18n.I18N;
import com.youyu.common.model.Result;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.support.ResourceBundleMessageSource;

/**
 * 国际化自动配置
 * <p>
 * 职责：
 * 1. 初始化 I18N 消息源
 * 2. 提供兜底 MessageSource（basename: base + messages），仅在容器中没有 MessageSource 时生效
 * <p>
 * 默认的 basename 由 {@link I18nEnvironmentPostProcessor} 以最低优先级写入 environment，
 * 因此正常情况下实际生效的是 Spring Boot {@code MessageSourceAutoConfiguration} 创建的 bean
 * （它带 {@code @AutoConfigureOrder(HIGHEST_PRECEDENCE)}，一定先于本类执行）。
 * 本类的 messageSource 只作为 Boot 未创建时的兜底。
 * <p>
 * 注意：不能在本配置类里字段注入自己提供的 messageSource（自引用），
 * Spring 严格模式下会报 BeanCurrentlyInCreationException；
 * 初始化逻辑改为独立 @Bean，通过方法参数注入。
 */
@Configuration(proxyBeanMethods = false)
public class I18nAutoConfiguration {

    /**
     * 兜底 MessageSource，加载 base（通用） + messages（业务领域）两个 basename。
     * 正常情况下 Spring Boot 会先创建 MessageSource，本 bean 不生效；
     * 业务需要调整 basename 时，直接配置 {@code spring.messages.basename} 即可。
     */
    @Bean
    @ConditionalOnMissingBean(MessageSource.class)
    public ResourceBundleMessageSource messageSource() {
        ResourceBundleMessageSource ms = new ResourceBundleMessageSource();
        ms.setBasenames("base", "messages");
        ms.setUseCodeAsDefaultMessage(true);
        ms.setFallbackToSystemLocale(false);
        ms.setDefaultEncoding("UTF-8");
        return ms;
    }

    /**
     * 初始化 I18N 静态入口（通过方法参数注入，避免配置类自引用）
     */
    @Bean
    public InitializingBean i18nInitializer(MessageSource messageSource) {
        return () -> {
            I18N.messageSource = messageSource;
            Result.successMsgSupplier = () -> I18N.msg(BaseI18nKey.MESSAGE_SUCCESS);
        };
    }
}
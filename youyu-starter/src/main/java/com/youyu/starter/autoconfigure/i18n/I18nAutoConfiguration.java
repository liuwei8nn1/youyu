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
 * 1. 提供默认 MessageSource（basename: base + messages），未被覆盖时生效
 * 2. 初始化 I18N 消息源
 * <p>
 * 注意：不能在本配置类里字段注入自己提供的 messageSource（自引用），
 * Spring 严格模式下会报 BeanCurrentlyInCreationException；
 * 初始化逻辑改为独立 @Bean，通过方法参数注入。
 */
@Configuration(proxyBeanMethods = false)
public class I18nAutoConfiguration {

    /**
     * 默认国际化 MessageSource，加载 base（通用） + messages（业务领域）两个 basename。
     * 业务需要更多 basename 时，自定义 {@link MessageSource} Bean 覆盖即可。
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
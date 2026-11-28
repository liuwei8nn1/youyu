package com.youyu.starter.autoconfigure.security;

import com.youyu.framework.security.encrypt.field.CryptoProperties;
import com.youyu.framework.security.encrypt.field.EncryptedFieldInterceptor;
import com.youyu.framework.security.encrypt.field.FieldCryptoService;
import com.youyu.framework.security.encrypt.field.batch.CryptoBatchService;
import org.apache.ibatis.plugin.Interceptor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 数据库字段加密自动配置
 * <p>
 * 配置：
 * <pre>{@code
 * youyu:
 *   crypto:
 *     enabled: true
 *     master-key: ${YOUYU_CRYPTO_MASTER_KEY:}
 * }</pre>
 * {@link FieldCryptoService} 始终注册（关闭时原样透传），业务代码可直接注入用于等值查询；
 * 开启后才注册 MyBatis 拦截器，对 {@code @EncryptedField} 字段自动加解密。
 * <p>
 * 跑批能力（{@link CryptoBatchService}）在加密开启时装配，供 xxl-job 等外部调度触发。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnClass(Interceptor.class)
@EnableConfigurationProperties(CryptoProperties.class)
public class FieldCryptoAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public FieldCryptoService fieldCryptoService(CryptoProperties properties) {
        return new FieldCryptoService(properties.isEnabled(), properties.getMasterKey());
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "youyu.crypto", name = "enabled", havingValue = "true")
    public EncryptedFieldInterceptor encryptedFieldInterceptor(FieldCryptoService fieldCryptoService) {
        return new EncryptedFieldInterceptor(fieldCryptoService);
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(prefix = "youyu.crypto", name = "enabled", havingValue = "true")
    static class BatchConfiguration {

        @Bean
        @ConditionalOnMissingBean
        @ConditionalOnBean(JdbcTemplate.class)
        public CryptoBatchService cryptoBatchService(JdbcTemplate jdbcTemplate,
                                                     FieldCryptoService fieldCryptoService) {
            return new CryptoBatchService(jdbcTemplate, fieldCryptoService);
        }
    }
}

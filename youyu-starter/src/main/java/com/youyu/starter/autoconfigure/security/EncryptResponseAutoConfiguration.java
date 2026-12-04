package com.youyu.starter.autoconfigure.security;

import com.youyu.framework.security.encrypt.ConverterBackedDataJsonSerializer;
import com.youyu.framework.security.encrypt.EncryptResponseBodyAdvice;
import com.youyu.framework.security.encrypt.ResponseEncryptProperties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter;

/**
 * 响应数据加密自动配置
 * <p>
 * 注册 {@link EncryptResponseBodyAdvice}，按优先级对 {@code Result.data} 做 AES-GCM 加密：
 * {@code global=true} 全局加密；否则 {@code @EncryptResponse} 注解；否则 {@code YY-Encrypt: 1} 请求头（调试/灰度）。
 * 密钥与网关签名 appSecret 共用（加盐派生隔离）。
 * <p>
 * data 序列化通过 {@link ConverterBackedDataJsonSerializer} 从响应实际选用的消息转换器上取其
 * 内部持有的 JSON mapper（与明文响应完全同源），将来全局替换序列化框架时无需改动本配置。
 * <p>
 * 配置（application.yml）：
 * <pre>{@code
 * youyu:
 *   response-encrypt:
 *     enabled: true
 *     global: false
 * }</pre>
 * 加密密钥由网关注入的 {@code YY-Resp-Key} 提供；没有该头（内部直连）时跳过加密。
 * 关闭方式：{@code youyu.response-encrypt.enabled=false}。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(prefix = "youyu.response-encrypt", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(ResponseEncryptProperties.class)
public class EncryptResponseAutoConfiguration {

	@Bean
	public EncryptResponseBodyAdvice encryptResponseBodyAdvice(ResponseEncryptProperties properties,
	                                                           ObjectProvider<RequestMappingHandlerAdapter> adapterProvider) {
		return new EncryptResponseBodyAdvice(properties, new ConverterBackedDataJsonSerializer(adapterProvider));
	}
}

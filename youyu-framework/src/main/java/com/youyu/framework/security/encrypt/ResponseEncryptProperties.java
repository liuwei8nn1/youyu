package com.youyu.framework.security.encrypt;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 响应加密配置属性
 * <p>
 * 配置示例（application.yml）：
 * <pre>{@code
 * app:
 *   response-encrypt:
 *     enabled: true             # 总开关，默认开启
 *     global: false             # 全局加密，默认关闭（依赖注解 + 请求头触发）
 *     secret: web-secret-key    # 与网关签名 appSecret 共用；生产通过环境变量注入强密钥
 *     salt: resp                # 派生密钥的盐，与签名 HMAC 隔离
 * }</pre>
 * <p>
 * 密钥约定：与网关 {@code api-sign.secrets.web-app} 共用同一把 appSecret，
 * 但派生时加盐，签名用 {@code HMAC-SHA256(secret, signStr)}、响应加密用
 * {@code AES-256(sha256(secret + salt))}，两者密钥名义分离、维护成本不变。
 * 生产环境务必通过环境变量覆盖默认值，避免默认密钥泄露后明文裸奔。
 */
@Data
@ConfigurationProperties(prefix = "app.response-encrypt")
public class ResponseEncryptProperties {

	/** 是否启用响应加密（默认开启，总开关；false 时注解、请求头触发均不生效） */
	private boolean enabled = true;

	/** 是否全局加密（默认关闭）；true 时所有 Result.data 都加密，忽略注解与请求头 */
	private boolean global = false;

	/** 对称密钥（与网关签名 appSecret 共用，默认与网关 fallback 一致） */
	private String secret = "web-secret-key";

	/** 派生密钥的盐，用于与签名 HMAC 的密钥隔离 */
	private String salt = "resp";
}

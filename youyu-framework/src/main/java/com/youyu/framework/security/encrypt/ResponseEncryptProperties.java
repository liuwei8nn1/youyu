package com.youyu.framework.security.encrypt;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 响应加密配置属性
 * <p>
 * 配置示例（application.yml）：
 * <pre>{@code
 * youyu:
 *   response-encrypt:
 *     enabled: true             # 总开关，默认开启
 *     global: false             # 全局加密，默认关闭（依赖注解 + 请求头触发）
 * }</pre>
 * <p>
 * 加密密钥只有一个来源：网关注入的 {@code YY-Resp-Key}
 * （验签后按请求方 appId 的 secret 派生 {@code sha256(secret + "resp")}）。
 * 没有该头说明是内部直连调用，此时**不加密**，避免用任何本地兜底密钥导致客户端解密失败。
 */
@Data
@ConfigurationProperties(prefix = "youyu.response-encrypt")
public class ResponseEncryptProperties {

	/** 是否启用响应加密（默认开启，总开关；false 时注解、请求头触发均不生效） */
	private boolean enabled = true;

	/** 是否全局加密（默认关闭）；true 时所有 Result.data 都加密，忽略注解与请求头 */
	private boolean global = false;
}

package com.youyu.framework.security.encrypt.field;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 数据库字段加密配置
 * <pre>{@code
 * youyu:
 *   crypto:
 *     enabled: true
 *     master-key: ${YOUYU_CRYPTO_MASTER_KEY:}   # 生产走环境变量
 * }</pre>
 * <p>
 * {@code master-key} 支持两种写法：
 * <ul>
 *   <li>普通字符串：按口令处理，SHA-256 后作为主密钥；</li>
 *   <li>{@code base64:xxxx}：Base64 解码后直接作为主密钥（至少 16 字节）。</li>
 * </ul>
 * 开启加密但主密钥为空时启动失败，避免「以为加密了、实际写明文」。
 */
@Data
@ConfigurationProperties(prefix = "youyu.crypto")
public class CryptoProperties {

    /** 是否启用字段加密，默认关闭 */
    private boolean enabled = false;

    /** 主密钥，生产环境必须通过环境变量注入 */
    private String masterKey;
}

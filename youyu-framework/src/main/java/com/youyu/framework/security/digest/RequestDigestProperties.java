package com.youyu.framework.security.digest;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 请求摘要校验配置
 * <p>
 * 配置示例：
 * <pre>
 * youyu:
 *   request-digest:
 *     enabled: true              # 总开关，默认开启
 * </pre>
 * <p>
 * body 缓存相关的边界参数（大小上限、跳过路径、跳过 Content-Type）
 * 统一移至 {@code youyu.request-body.*}，见 {@code RequestBodyProperties}——
 * 它们约束的是「body 缓存」这个公共行为（摘要校验与 body 日志共用），
 * 不专属于摘要校验。
 */
@Data
@ConfigurationProperties(prefix = "youyu.request-digest")
public class RequestDigestProperties {

    /** 总开关：关闭后过滤器完全不参与请求处理 */
    private boolean enabled = true;
}

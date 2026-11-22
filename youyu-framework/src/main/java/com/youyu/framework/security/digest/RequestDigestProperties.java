package com.youyu.framework.security.digest;

import java.util.ArrayList;
import java.util.List;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 请求摘要校验配置
 * <p>
 * 配置示例：
 * <pre>
 * app:
 *   request-digest:
 *     enabled: true              # 总开关，默认开启
 *     required: true             # 未携带摘要头时是否拒绝，默认强制
 *     header-name: YY-Digest     # 统一摘要头
 *     max-body-bytes: 1048576    # 单请求体上限，超过直接 413
 *     skip-paths:
 *       - /api/file/upload
 *     skip-content-types:
 *       - multipart/
 * </pre>
 */
@Data
@ConfigurationProperties(prefix = "app.request-digest")
public class RequestDigestProperties {

    /** 总开关：关闭后过滤器完全不参与请求处理 */
    private boolean enabled = true;

    /**
     * 是否强制要求携带摘要头
     * <p>
     * true（默认）：带请求体的请求未携带 {@code YY-Digest} 直接拒绝；
     * false：只有客户端带了 {@code YY-Digest} 才校验，公共接口不受影响。
     * <p>
     * 无论开关如何，以下请求始终放行：{@code /internal/**} 服务间调用（Feign 不带摘要）、
     * 无请求体的请求（GET、空 body 的 POST）、multipart 上传以及 {@code skip-paths} 配置的路径。
     */
    private boolean required = true;

    /** 统一摘要头名称，JSON 与 form-urlencoded 共用 */
    private String headerName = "YY-Digest";

    /** 允许校验的最大请求体字节数，超过直接返回 413，避免大报文打穿内存 */
    private long maxBodyBytes = 1024L * 1024;

    /** 跳过校验的路径前缀（不使用通配符，保持可预期） */
    private List<String> skipPaths = new ArrayList<>();

    /** 跳过校验的 Content-Type 前缀，默认跳过所有 multipart 上传 */
    private List<String> skipContentTypes = new ArrayList<>(List.of("multipart/"));
}

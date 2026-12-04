package com.youyu.framework.web.request;

import java.util.ArrayList;
import java.util.List;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 请求体缓存配置
 * <p>
 * 配置示例：
 * <pre>
 * youyu:
 *   request-body:
 *     max-size: 1048576         # 单请求体缓存上限（字节），默认 1MB
 *     skip-paths:               # 不缓存、不校验摘要、不输出 body 日志的路径前缀
 *       - /api/file/upload
 *     skip-content-types:       # 跳过的 Content-Type 前缀，默认跳过所有 multipart 上传
 *       - multipart/
 * </pre>
 * <p>
 * 注意：主 413 口径在 ng / 网关（按 Content-Length 拦截）；本上限只约束
 * 「业务服务要不要把 body 读进堆缓存」，超限的代价是<b>不缓存、不验摘要、不输出 body 日志</b>，
 * 不是直接拒绝请求。
 */
@Data
@ConfigurationProperties(prefix = "youyu.request-body")
public class RequestBodyProperties {

    /**
     * 允许缓存的请求体最大字节数，默认 1MB。
     * <p>
     * 常规 JSON 请求只有几 KB；1MB 足以覆盖富文本等大 body 场景，个别更大的
     * 接口由所在服务单独调高该配置。文件上传走 {@code skip-content-types}
     * （multipart/）被剔除，不受此限制。虚拟线程高并发下缓存的 body 常驻堆内，
     * 默认值宁小勿大，避免大 body 打爆内存。
     * <p>
     * Content-Length 已知超限：不读流、不缓存，打 warn 日志后直接放行（由 ng/网关拒）；
     * chunked 读取中超限：内存已消耗，放行只会把残缺 body 交给 {@code @RequestBody}，
     * 此时返回 400 止损。
     */
    private long maxSize = 1024L * 1024;

    /** 跳过缓存与摘要校验的路径前缀（不使用通配符，保持可预期） */
    private List<String> skipPaths = new ArrayList<>();

    /** 跳过缓存的 Content-Type 前缀，默认跳过所有 multipart 上传 */
    private List<String> skipContentTypes = new ArrayList<>(List.of("multipart/"));
}

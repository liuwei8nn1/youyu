package com.youyu.basics.infrastructure.file;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 文件存储配置。
 * <p>
 * 配置示例：
 * <pre>
 * youyu:
 *   file:
 *     storage-type: local                        # 存储类型：local（默认）/ s3
 *     local-dir: /data/files                     # 本地文件存储绝对目录
 *     public-base-url: https://api.example.com   # 对外基址（网关）
 *     max-size: 104857600                        # 单文件上限（字节），默认 100MB
 *     upload-ttl-seconds: 600                    # PENDING 初始有效期
 *     confirm-ttl-seconds: 300                   # PUT 成功后的确认窗口
 *     download-url-ttl-seconds: 3600             # 下载地址默认有效期
 *     download-url-max-ttl-seconds: 604800       # 下载地址可指定有效期上限（7 天）
 *     max-pending-per-user: 10                   # 单用户并发 PENDING 上限
 *     allowed-extensions: jpg,png,pdf,csv         # 扩展名白名单
 *     cleanup:
 *       enabled: true
 *       cron: "0 0 3 * * ?"
 *       pending-retention-hours: 24
 *       deleted-retention-days: 30
 *       delete-physical: true
 * </pre>
 * 存储实现由 {@code storage-type} 驱动装配（见 {@link FileStorageConfig}）。
 */
@Data
@Component
@ConfigurationProperties(prefix = "youyu.file")
public class FileStorageProperties {

    /** 存储类型：local（本地目录）/ s3；据此选择装配哪个存储实现。 */
    private String storageType = "local";

    /** 本地文件存储绝对目录（正式目录；临时目录固定为其下的 {@code tmp}）。 */
    private String localDir = "./upload";

    /**
     * 对外访问基址（网关地址，如 https://api.example.com）。
     * <p>
     * 拼上传地址与下载地址用，必须指向<b>网关</b>而不是文件服务本身——本地 PUT 要走网关验签与登录态。
     * 留空时返回相对路径（{@code /api/v1/...}），由前端按同源处理。
     */
    private String publicBaseUrl = "";

    /** 单文件大小上限（字节），默认 100MB。 */
    private long maxSize = 100L * 1024 * 1024;

    /**
     * PENDING 记录的初始有效期（秒），从 presign 起算。
     * <p>
     * 只约束「建槽位到开始传输」以及「慢网上传的总时长」；PUT 成功后会用
     * {@link #confirmTtlSeconds} 覆盖，给 confirm 一个独立窗口。
     */
    private long uploadTtlSeconds = 600;

    /**
     * PUT 成功后的确认窗口（秒）。
     * <p>
     * 与 {@link #uploadTtlSeconds} 分开的原因：TTL 若从 presign 起算且不续期，
     * 大文件慢网传输会把窗口直接耗尽，confirm 时记录已过期。续期后这个问题消失。
     */
    private long confirmTtlSeconds = 300;

    /** 下载地址默认有效期（秒），默认 1 小时。 */
    private long downloadUrlTtlSeconds = 3600;

    /**
     * 下载地址可指定有效期的上限（秒），默认 7 天。
     * <p>
     * 调用方（内部服务 {@code /internal/file/urls}、对外 {@code /file/urls}）可传自己的 TTL，
     * 但不得超过此值：下载令牌无状态、签发后不可吊销，窗口越长泄露风险越大。
     * 需要更长有效期时，应改为“存 fileId、用时再换”，而不是把 URL 长期发出去。
     */
    private long downloadUrlMaxTtlSeconds = 604800;

    /**
     * 单用户同时存在的 PENDING 记录上限。
     * <p>
     * 防「反复调 presign 但不上传」把磁盘/临时区刷满；超过直接拒绝建槽位。
     * 统计只算未过期（{@code expire_at > now}）的记录，过期记录不占配额。
     */
    private int maxPendingPerUser = 10;

    /**
     * 单用户已发布文件的累计容量上限（字节），默认 1GB；{@code 0} 或负数表示不限。
     * <p>
     * 与 {@link #maxPendingPerUser} 是两个不同维度：并发数只约束「同时几个未完成的上传」，
     * 一个用户完全可以一个一个地传满磁盘 —— 这条才是真正的容量闸门。
     * 统计口径为 {@code state = PUBLISHED} 且未逻辑删除的 {@code file_size} 之和。
     */
    private long maxTotalBytesPerUser = 1024L * 1024 * 1024;

    /**
     * 文件令牌密钥（下载令牌的 AES-GCM 密钥来源）。
     * <p>
     * 必须独立于 {@code jwt.secret} / {@code api-sign} 的 appSecret / 响应加密密钥，
     * 避免一处泄露全线失守。生产通过环境变量 {@code FILE_TOKEN_SECRET} 注入，缺失即启动失败。
     */
    private String tokenSecret;

    /**
     * 扩展名白名单（小写、不含点）。
     * <p>
     * 不在白名单内直接拒绝，同时决定 {@code Content-Type}：一个扩展名只映射一个 MIME，
     * 客户端无法把 html/svg 伪装成图片上传。
     */
    private List<String> allowedExtensions = List.of(
            "jpg", "jpeg", "png", "gif", "webp", "bmp",
            "pdf", "csv", "txt", "xls", "xlsx", "doc", "docx", "zip", "mp4");

    /** 过期数据清理配置。 */
    private Cleanup cleanup = new Cleanup();

    /** 短链配置。 */
    private ShortLink shortLink = new ShortLink();

    /**
     * 短链配置：对外长期链接 {@code /f/{code}} 的相关参数。
     */
    @Data
    public static class ShortLink {

        /**
         * 短链可指定有效期的上限（秒），默认 10 年。
         * <p>
         * 只用于防误传（例如把毫秒当秒），不构成业务限制：
         * <b>不传 {@code ttlSeconds} 时短链是永久的</b>，不受此值影响。
         */
        private long maxTtlSeconds = 315360000;

        /**
         * 跳转时签发的下载地址有效期（秒），默认 5 分钟。
         * <p>
         * 要短：这个地址才是真正带授权的凭证，长窗口会让「可撤销」失去意义。
         */
        private long redirectTtlSeconds = 300;

        /**
         * 短码长度，默认 10。
         * <p>
         * Base62 下 62^10 ≈ 8.4e17，配合随机生成与访问限流，枚举不可行。
         */
        private int codeLength = 10;
    }

    /**
     * 清理任务配置：两类对象语义完全不同，分别配置。
     * <ul>
     *   <li><b>PENDING 超期</b>：用户放弃上传留下的垃圾，记录本身无价值，删记录 + 删临时文件；</li>
     *   <li><b>已逻辑删除</b>：业务已解除引用，记录要留档，只清正式区物理文件。</li>
     * </ul>
     */
    @Data
    public static class Cleanup {

        /** 是否启用清理任务（关闭后磁盘只增不减，仅用于无文件系统权限的降级场景）。 */
        private boolean enabled = true;

        /** 执行周期，默认每天凌晨 3 点。 */
        private String cron = "0 0 3 * * ?";

        /** PENDING 记录超过多少小时视为垃圾。 */
        private long pendingRetentionHours = 24;

        /** 逻辑删除后保留多少天再清正式区物理文件。 */
        private long deletedRetentionDays = 30;

        /**
         * 是否删除物理文件。
         * <p>
         * {@code false} 时只清数据库记录，物理文件交给运维脚本 —— 用于文件系统与库不在同一环境的场景。
         * <b>关闭后磁盘不会被本任务回收</b>，需运维侧有替代手段。
         */
        private boolean deletePhysical = true;

        /** 单轮最多处理多少条，避免一次性扫全表。 */
        private int batchSize = 200;
    }
}

package com.youyu.basics.domain.file;

import java.util.Locale;
import java.util.Set;

/**
 * 文件访问策略（领域值对象）：大小上限、上传/确认有效期、下载地址有效期、并发槽位上限、累计容量上限、扩展名白名单。
 * <p>
 * 由基础设施层按配置装配成 Bean 注入应用层，避免应用层直接依赖配置类。
 *
 * @param maxSize               单文件大小上限（字节）
 * @param uploadTtlSeconds      PENDING 记录的初始有效期（秒），从 presign 起算
 * @param confirmTtlSeconds     PUT 成功后的确认窗口（秒）；与传输窗口分开，避免大文件慢网把窗口耗尽
 * @param downloadUrlTtlSeconds 下载地址默认有效期（秒）
 * @param downloadUrlMaxTtlSeconds 下载地址可指定的有效期上限（秒）；调用方传的 ttl 不得超过它
 * @param maxPendingPerUser     单用户同时存在的 PENDING 记录上限（防刷磁盘）
 * @param maxTotalBytesPerUser  单用户已发布文件的累计容量上限（字节），{@code <=0} 表示不限
 * @param allowedExtensions     允许的扩展名（小写、不含点）
 */
public record FileUploadPolicy(long maxSize, long uploadTtlSeconds, long confirmTtlSeconds,
                               long downloadUrlTtlSeconds, long downloadUrlMaxTtlSeconds,
                               int maxPendingPerUser, long maxTotalBytesPerUser,
                               Set<String> allowedExtensions) {

    public FileUploadPolicy {
        allowedExtensions = allowedExtensions == null ? Set.of() : Set.copyOf(allowedExtensions);
        if (maxPendingPerUser <= 0) {
            maxPendingPerUser = 10;
        }
        // 上限缺省或小于默认值时，兜底为「默认值」，避免出现「默认合法但显式传值被拒」的矛盾
        if (downloadUrlMaxTtlSeconds < downloadUrlTtlSeconds) {
            downloadUrlMaxTtlSeconds = downloadUrlTtlSeconds;
        }
    }

    /**
     * 扩展名是否在白名单内。
     */
    public boolean allows(String extension) {
        if (extension == null) {
            return false;
        }
        return allowedExtensions.contains(extension.toLowerCase(Locale.ROOT));
    }
}

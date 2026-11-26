package com.youyu.basics.infrastructure.file.task;

import com.youyu.basics.domain.file.FileStorageGateway;
import com.youyu.basics.domain.file.model.File;
import com.youyu.basics.domain.file.repository.FileRepository;
import com.youyu.basics.infrastructure.file.FileStorageProperties;
import com.youyu.framework.cache.lock.DistributedLock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;

import java.util.List;

/**
 * 文件过期数据清理任务。
 * <p>
 * <b>两类对象，语义完全不同，必须分开处理</b>：
 * <ol>
 *   <li><b>PENDING 超期</b>：用户 presign 了但没上传/没确认，记录本身没有价值。
 *       删临时区文件 + 物理删记录（不是逻辑删，否则表只增不减）；</li>
 *   <li><b>已逻辑删除</b>：业务已解除引用，记录要留档到保留期结束。
 *       到期后清正式区物理文件并删记录。</li>
 * </ol>
 * <b>为什么不用引用计数</b>：要在每张业务表维护 +1/-1，漏一处就泄漏；而「逻辑删除」
 * 本身就是「我确认这个文件不要了」的明确信号，不需要再问别人。共享中的文件不会有人去
 * 逻辑删除它，天然安全。
 * <p>
 * <b>配额与清理的关系</b>：配额统计只算 {@code expire_at > now} 的记录，所以即使任务
 * 某次没跑、表里积压了过期 PENDING，也不会占用户的并发额度。
 *
 * @see FileStorageProperties.Cleanup
 */
@Slf4j
@RequiredArgsConstructor
public class FileCleanupTask {

    private static final String LOCK_KEY = "file:cleanup:lock";

    private final FileRepository fileRepository;
    private final FileStorageGateway fileStorageGateway;
    private final FileStorageProperties properties;
    private final ObjectProvider<DistributedLock> distributedLockProvider;

    /**
     * 执行一轮清理。
     * <p>
     * 由 {@code @Scheduled} 触发；多实例部署时用分布式锁抢占，避免同一批记录被重复处理
     * （处理本身是幂等的，锁只是减少白耗）。没有分布式锁时退化为每台各自跑。
     */
    public void cleanup() {
        FileStorageProperties.Cleanup config = properties.getCleanup();
        if (!config.isEnabled()) {
            return;
        }
        DistributedLock lock = distributedLockProvider.getIfAvailable();
        if (lock == null) {
            doCleanup(config);
            return;
        }
        try {
            lock.executeWithLock(LOCK_KEY, () -> {
                doCleanup(config);
                return null;
            });
        } catch (RuntimeException e) {
            // Redis 抖动、锁竞争、数据库查询失败都不该让调度线程持续报错：
            // 清理是幂等的，本轮跳过，下一轮会重新扫到同一批记录。
            log.warn("文件清理任务执行失败，本轮跳过: {}", e.getMessage());
        }
    }

    private void doCleanup(FileStorageProperties.Cleanup config) {
        long now = System.currentTimeMillis() / 1000;
        int pendingRemoved = cleanExpiredPending(config, now);
        int deletedRemoved = cleanDeleted(config, now);
        if (pendingRemoved > 0 || deletedRemoved > 0) {
            log.info("文件清理完成: pending={}, deleted={}", pendingRemoved, deletedRemoved);
        }
    }

    /**
     * 清理 PENDING 超期记录。
     * <p>
     * 这些记录的临时文件在 {@code tmp/{fileId}}，正常路径下 confirm 会把它移走；
     * 留在这里说明上传被放弃，直接删掉。
     */
    private int cleanExpiredPending(FileStorageProperties.Cleanup config, long now) {
        long deadline = now - config.getPendingRetentionHours() * 3600;
        List<File> expired = fileRepository.findExpiredPending(deadline, config.getBatchSize());
        if (expired.isEmpty()) {
            return 0;
        }
        int removed = 0;
        for (File file : expired) {
            try {
                if (config.isDeletePhysical()) {
                    fileStorageGateway.discard(file.getFileId());
                }
                fileRepository.removePhysically(file.getFileId());
                removed++;
            } catch (RuntimeException e) {
                // 单条失败不影响其余记录，下一轮还会扫到
                log.warn("清理 PENDING 记录失败: fileId={}", file.getFileId(), e);
            }
        }
        return removed;
    }

    /**
     * 清理逻辑删除超过保留期的记录，并回收正式区物理文件。
     * <p>
     * 关闭 {@code delete-physical} 时只删记录、不碰磁盘 —— 适用于文件系统与数据库
     * 不在同一环境的部署，此时物理文件必须由运维侧有替代清理手段，否则磁盘只增不减。
     */
    private int cleanDeleted(FileStorageProperties.Cleanup config, long now) {
        long deadline = now - config.getDeletedRetentionDays() * 86400;
        List<File> deleted = fileRepository.findDeletedBefore(deadline, config.getBatchSize());
        if (deleted.isEmpty()) {
            return 0;
        }
        int removed = 0;
        for (File file : deleted) {
            try {
                if (config.isDeletePhysical()) {
                    fileStorageGateway.delete(file.getStoragePath());
                }
                fileRepository.removePhysically(file.getFileId());
                removed++;
            } catch (RuntimeException e) {
                log.warn("清理已删除文件失败: fileId={}", file.getFileId(), e);
            }
        }
        return removed;
    }
}

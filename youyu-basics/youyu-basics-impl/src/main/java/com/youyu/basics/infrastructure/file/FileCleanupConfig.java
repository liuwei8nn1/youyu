package com.youyu.basics.infrastructure.file;

import com.youyu.basics.domain.file.FileStorageGateway;
import com.youyu.basics.domain.file.repository.FileRepository;
import com.youyu.basics.infrastructure.file.task.FileCleanupTask;
import com.youyu.framework.cache.lock.DistributedLock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * 文件清理任务装配。
 * <p>
 * {@code @EnableScheduling} 放在这里而不是启动类：清理任务默认开启，但允许通过
 * {@code youyu.file.cleanup.enabled=false} 整体关掉（无文件系统权限的降级部署）。
 * 条件不满足时本配置类不装配，也就不会打开全局调度。
 * <p>
 * 若同一应用里还有别的 {@code @Scheduled} 任务（如 MQ 补偿），重复的
 * {@code @EnableScheduling} 是幂等的，不会重复调度。
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "youyu.file.cleanup", name = "enabled",
        havingValue = "true", matchIfMissing = true)
public class FileCleanupConfig {

    @Bean
    public FileCleanupTask fileCleanupTask(FileRepository fileRepository,
                                           FileStorageGateway fileStorageGateway,
                                           FileStorageProperties properties,
                                           ObjectProvider<DistributedLock> distributedLockProvider) {
        return new FileCleanupTask(fileRepository, fileStorageGateway, properties, distributedLockProvider);
    }

    /**
     * 触发入口：cron 表达式可配，默认每天凌晨 3 点。
     */
    @Bean
    public ScheduledTrigger fileCleanupTrigger(FileCleanupTask task) {
        return new ScheduledTrigger(task);
    }

    /**
     * 把 {@code @Scheduled} 挂在独立 Bean 上，避免 {@link FileCleanupTask} 自身依赖调度注解，
     * 便于单元测试里直接调 {@code cleanup()}。
     */
    public static class ScheduledTrigger {

        private final FileCleanupTask task;

        public ScheduledTrigger(FileCleanupTask task) {
            this.task = task;
        }

        @Scheduled(cron = "${youyu.file.cleanup.cron:0 0 3 * * ?}")
        public void run() {
            task.cleanup();
        }
    }
}

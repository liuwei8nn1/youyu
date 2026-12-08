package com.youyu.framework.mq.compensation.infrastructure.task;

import com.youyu.framework.cache.lock.DistributedLock;
import com.youyu.framework.mq.compensation.application.service.MessageCompensationService;
import com.youyu.framework.mq.compensation.config.MqCompensationProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.scheduling.annotation.Scheduled;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * MQ 消息补偿定时任务（框架提供的可选触发入口）
 * <p>
 * 职责：
 * 1. 按固定间隔调用 {@link MessageCompensationService#execute()}
 * 2. 多实例部署时，通过 {@link DistributedLock} 抢占执行权，避免同一批消息被重复重发
 *    （锁只决定“谁来跑这一轮”，单条记录的防重由服务内部的逐条抢占负责）
 * <p>
 * 装配方式：
 * 由 youyu-starter 的 {@code MqCompensationAutoConfiguration} 以 @Bean 注册，
 * <b>默认不装配</b>：不开启则失败消息只会落在补偿表里不重发，
 * 所以开启与否是一个需要确认的显式决定，而不是静默默认。
 * <p>
 * 开启方式（二选一）：
 * <ul>
 *   <li>{@code youyu.mq.compensation.schedule.enabled=true}：装配本任务（同时框架会开启 {@code @EnableScheduling}）。
 *       <b>多实例部署请确保已引入 Redis</b>，否则没有唯一的 {@link DistributedLock}，
 *       每台实例都会各自扫描同一批记录（重复重发由逐条抢占拦住，但会白耗扫描，
 *       首次执行会打一条 warn 日志提醒）</li>
 *   <li>不开启本任务：自己注入 {@link MessageCompensationService} 接 XXL-Job 等分布式调度，
 *       由调度平台保证单实例执行（starter 已内置 {@code mqCompensationJob} Handler；
 *       检测到 {@code xxl.job.enabled=true} 时本任务不会被装配）</li>
 * </ul>
 * 关闭方式：{@code youyu.mq.compensation.enabled=false} 整个补偿机制都不装配。
 *
 * @see MessageCompensationService
 */
@Slf4j
@RequiredArgsConstructor
public class MqCompensationTask {

    private final MessageCompensationService compensationService;
    private final MqCompensationProperties properties;

    /**
     * 分布式锁提供者。
     * 使用 ObjectProvider 而非直接依赖，是为了兼容未引入 Redis 的单实例场景
     * （此时退化为"每台实例各自扫描"，同一条记录靠逐条抢占拦住重复）。
     */
    private final ObjectProvider<DistributedLock> distributedLockProvider;

    /**
     * 锁 Key 必须包含应用名：不同微服务各有独立补偿库，但共用同一个 Redis，
     * 若 Key 相同会互相阻塞，导致其他服务的补偿永远抢不到锁。
     */
    private final String lockKey;

    /** 无分布式锁的提醒只打一次，避免每轮刷屏 */
    private final AtomicBoolean noLockWarned = new AtomicBoolean(false);

    /**
     * 定时执行补偿
     * <p>
     * 间隔与首次延迟通过配置占位符读取，默认 60 秒执行一次、启动后 10 秒才开始，
     * 避开服务启动最高峰（连接建立、连接池初始化等）抢资源——首轮只是扫描一批记录，
     * 负载很轻，10 秒足以越过启动最激烈的阶段，不必为它拖慢积压消息的补发。
     * <p>
     * 锁的持有时间默认交给 watchdog 续期（见 {@code acquireLock}），调度本身不假设单轮多久能跑完。
     */
    @Scheduled(fixedRateString = "${youyu.mq.compensation.schedule.fixed-rate-ms:60000}",
               initialDelayString = "${youyu.mq.compensation.schedule.initial-delay-ms:10000}")
    public void executeCompensation() {
        try {
            if (tryAcquireAndRun()) {
                return;
            }
            // 没抢到锁属于正常情况（多实例下只有一个实例执行），用 debug 避免刷屏
            log.debug("其他实例正在执行 MQ 消息补偿，本次跳过，lockKey: {}", lockKey);
        } catch (InterruptedException e) {
            // 必须恢复中断标志，否则线程池 / 停机流程感知不到中断，进程无法正常关闭
            Thread.currentThread().interrupt();
            log.warn("等待 MQ 补偿分布式锁时被中断，本轮提前结束，lockKey: {}", lockKey);
        } catch (Exception e) {
            // 这里必须兜住异常，否则调度线程异常退出后任务将不再执行
            log.error("MQ 消息补偿任务执行异常", e);
        }
    }

    /**
     * 尝试获取分布式锁并执行补偿
     *
     * @return true 表示本次由当前实例执行了补偿
     * @throws InterruptedException 等待锁被中断
     */
    private boolean tryAcquireAndRun() throws InterruptedException {
        // getIfUnique：存在多个 DistributedLock 实现时返回 null（降级为单机执行），
        // 而 getIfAvailable 会直接抛 NoUniqueBeanDefinitionException 使任务每轮失败
        DistributedLock distributedLock = distributedLockProvider.getIfUnique();

        // 无分布式锁实现：单机模式直接执行
        if (distributedLock == null) {
            if (noLockWarned.compareAndSet(false, true)) {
                log.warn("未检测到唯一的 DistributedLock（未引入 Redis？）：MQ 补偿将以单机模式执行，"
                        + "多实例部署时每台实例都会扫同一批记录（重复重发由逐条抢占拦住，但会白耗扫描）。"
                        + "单实例可忽略本提醒；多实例请引入 Redis，"
                        + "或关闭 youyu.mq.compensation.schedule.enabled 改用分布式调度平台");
            }
            compensationService.execute();
            return true;
        }

        // waitTime=0：抢不到就放弃本轮，不排队，避免多个实例串行重复执行
        long leaseSeconds = properties.getSchedule().getLockLeaseSeconds();
        if (!acquireLock(distributedLock, leaseSeconds)) {
            return false;
        }

        long startedAt = System.currentTimeMillis();
        try {
            compensationService.execute();
        } finally {
            // 只有显式配了正数租约（leaseSeconds > 0）时，锁才会到期自动失效、watchdog 不续期，才需要拿单轮耗时去比较
            long elapsedSeconds = (System.currentTimeMillis() - startedAt) / 1000;
            if (leaseSeconds > 0 && elapsedSeconds >= leaseSeconds) {
                log.warn("本轮 MQ 补偿耗时 {} 秒，已达到锁租约 {} 秒：锁已提前失效，其他实例可并发补偿，"
                        + "请调大 youyu.mq.compensation.schedule.lock-lease-seconds、调小 batch-size，或置 0 交给 watchdog 续期",
                        elapsedSeconds, leaseSeconds);
            }
            try {
                distributedLock.unlock(lockKey);
            } catch (Exception unlockException) {
                // 锁可能已不属于当前线程，此时主动解锁会被拒绝；不能影响调度线程
                log.warn("释放 MQ 补偿分布式锁失败，lockKey: {}", lockKey, unlockException);
            }
        }
        return true;
    }

    /**
     * 加锁：默认（{@code lock-lease-seconds <= 0}）不传租约，由 Redisson watchdog 自动续期，
     * 避免单轮补偿耗时超过预估租约后锁中途失效；配了正数才用固定租约（需大于单轮最坏耗时）
     *
     * @throws InterruptedException 等待锁被中断
     */
    private boolean acquireLock(DistributedLock distributedLock, long leaseSeconds) throws InterruptedException {
        return leaseSeconds > 0
            ? distributedLock.tryLock(lockKey, 0, leaseSeconds)
            : distributedLock.tryLock(lockKey, 0);
    }
}

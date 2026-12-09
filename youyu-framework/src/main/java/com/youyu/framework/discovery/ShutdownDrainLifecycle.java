package com.youyu.framework.discovery;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.cloud.client.serviceregistry.AbstractAutoServiceRegistration;
import org.springframework.context.SmartLifecycle;

/**
 * 停机前提前从注册中心注销，并等待订阅端收到推送。
 * <p>
 * Spring Cloud 2025.1（Commons 5）的 {@code AbstractAutoServiceRegistration} 通过
 * {@code @PreDestroy} 注销，发生在 SmartLifecycle 停止阶段之后的 Bean 销毁阶段；
 * 而 Boot 的优雅停机（{@code WebServerGracefulShutdownLifecycle}）是
 * {@code SmartLifecycle.DEFAULT_PHASE - 1024}。结果是 Web 服务器先停止接收新请求，
 * Nacos 注销反而在最后。这段窗口里调用方仍能从 Nacos 拿到该实例，请求会打到
 * 已经不再接新连接的进程上。
 * <p>
 * 本生命周期用 {@link SmartLifecycle#DEFAULT_PHASE}（最高）先执行：
 * <ol>
 *   <li>调用 {@link AbstractAutoServiceRegistration#stop()} 立即从 Nacos 注销；</li>
 *   <li>等待 {@code youyu.discovery.shutdown-drain-millis}（默认 3000ms），
 *       让网关 / Feign 订阅端收到实例列表变更；</li>
 *   <li>之后才进入 Boot 的 graceful 阶段，停止接收新请求并处理在途请求。</li>
 * </ol>
 * 注销失败只记日志、不阻断停机：Nacos 心跳超时也会让实例变为不健康，最终由 K8s 终止。
 * drain 期间应用仍在正常处理请求，因此不会丢请求。
 */
public class ShutdownDrainLifecycle implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(ShutdownDrainLifecycle.class);

    private final ObjectProvider<AbstractAutoServiceRegistration<?>> registrationProvider;

    /** 注销后等待订阅端刷新的时长；&lt;= 0 表示不等待。 */
    private final long drainMillis;

    private volatile boolean running;

    public ShutdownDrainLifecycle(ObjectProvider<AbstractAutoServiceRegistration<?>> registrationProvider,
                                  long drainMillis) {
        this.registrationProvider = registrationProvider;
        this.drainMillis = drainMillis;
    }

    @Override
    public void start() {
        this.running = true;
    }

    @Override
    public void stop() {
        this.running = false;
        // 实例化阶段再取 Bean：避免 @ConditionalOnBean 在自动配置排序不确定时误判
        AbstractAutoServiceRegistration<?> registration = this.registrationProvider.getIfAvailable();
        if (registration == null || !registration.isRunning()) {
            return;
        }
        try {
            registration.stop();
        } catch (Exception ex) {
            log.warn("服务注销失败，跳过停机前 drain：{}", ex.getMessage(), ex);
            return;
        }
        sleepDrain();
    }

    private void sleepDrain() {
        if (this.drainMillis <= 0) {
            return;
        }
        try {
            Thread.sleep(this.drainMillis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public boolean isRunning() {
        return this.running;
    }

    @Override
    public int getPhase() {
        // 最高 phase：必须早于 Boot 的 graceful（DEFAULT_PHASE - 1024）执行
        return SmartLifecycle.DEFAULT_PHASE;
    }
}

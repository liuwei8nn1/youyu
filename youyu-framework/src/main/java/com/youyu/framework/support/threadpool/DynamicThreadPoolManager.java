package com.youyu.framework.support.threadpool;

import com.youyu.framework.context.ContextTaskDecorator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.support.BeanDefinitionBuilder;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.beans.factory.support.BeanDefinitionRegistryPostProcessor;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.cloud.context.environment.EnvironmentChangeEvent;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.context.ApplicationEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.context.EnvironmentAware;
import org.springframework.core.Ordered;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionHandler;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * 动态线程池管理器。
 * <p>
 * 只做两件事：
 * <ol>
 *   <li>启动时按 {@code youyu.thread-pool.pools.*} 注册 {@link ThreadPoolTaskExecutor} Bean；</li>
 *   <li>Nacos 配置变更后，拿到已有 Bean 调 {@code setCorePoolSize / setMaxPoolSize}。</li>
 * </ol>
 * 刻意不做的：队列容量运行期调整、运行期新增/销毁池、指标看板、自动扩缩容。
 * <p>
 * 与业务自建线程池的关系：
 * <ul>
 *   <li>业务已用 {@code @Bean("reportExecutor")} 声明同名 Bean 时，<b>跳过注册</b>，不覆盖、不报错；</li>
 *   <li>配置里出现同名池时，刷新会对业务 Bean 调参（仅当它是 {@link ThreadPoolTaskExecutor} 或 {@link ThreadPoolExecutor}）；</li>
 *   <li>Bean 类型不匹配时只打 WARN，不影响启动。</li>
 * </ul>
 */
@Slf4j
public class DynamicThreadPoolManager implements BeanDefinitionRegistryPostProcessor,
        EnvironmentAware, ApplicationContextAware,
        ApplicationListener<ApplicationEvent>, Ordered {

    private static final String PREFIX = "youyu.thread-pool";

    private static final String EXECUTOR_SUFFIX = "Executor";

    private final DynamicThreadPoolMetrics metrics;

    private Environment environment;

    private ApplicationContext applicationContext;

    public DynamicThreadPoolManager(DynamicThreadPoolMetrics metrics) {
        this.metrics = metrics;
    }

    /** 记录启动时生效的队列容量，用于提示「运行期改队列无效」。 */
    private final Map<String, Integer> appliedQueueCapacities = new ConcurrentHashMap<>();

    /** 上一次已知的池名集合，用于提示新增/删除的池。 */
    private final Set<String> configuredPoolNames = ConcurrentHashMap.newKeySet();

    @Override
    public void postProcessBeanDefinitionRegistry(BeanDefinitionRegistry registry) {
        DynamicThreadPoolProperties properties = bind();
        if (!properties.isEnabled()) {
            return;
        }
        Map<String, DynamicThreadPoolProperties.PoolConfig> pools = properties.getPools();
        if (pools == null || pools.isEmpty()) {
            log.info("[thread-pool] 未配置 pools，跳过线程池注册");
            return;
        }

        pools.forEach((poolName, config) -> {
            if (poolName == null || poolName.isBlank() || config == null) {
                return;
            }
            configuredPoolNames.add(poolName);
            String beanName = beanName(poolName);
            if (registry.containsBeanDefinition(beanName)) {
                // 业务自己声明了同名 Bean：不覆盖，交给刷新阶段按配置调参
                log.info("[thread-pool] Bean [{}] 已存在，跳过自动注册；若为线程池，配置变更时按需调参", beanName);
                return;
            }
            register(registry, poolName, beanName, config);
        });
    }

    private void register(BeanDefinitionRegistry registry,
                          String poolName,
                          String beanName,
                          DynamicThreadPoolProperties.PoolConfig config) {
        int core = core(config);
        int max = max(core, config);
        int queue = queue(config);

        BeanDefinitionBuilder builder = BeanDefinitionBuilder
                .genericBeanDefinition(ThreadPoolTaskExecutor.class);
        builder.addPropertyValue("corePoolSize", core);
        builder.addPropertyValue("maxPoolSize", max);
        builder.addPropertyValue("queueCapacity", queue);
        builder.addPropertyValue("keepAliveSeconds", keepAlive(config));
        builder.addPropertyValue("threadNamePrefix", poolName + "-");
        builder.addPropertyValue("waitForTasksToCompleteOnShutdown", true);
        builder.addPropertyValue("awaitTerminationSeconds", awaitTermination(config));
        // 用户、登录态商户号、TraceId 透传到执行线程，任务结束后恢复工作线程原上下文
        builder.addPropertyValue("taskDecorator", ContextTaskDecorator.INSTANCE);
        // 队列满时的处理策略可配，默认 CallerRuns：由调用线程执行，天然形成背压
        builder.addPropertyValue("rejectedExecutionHandler", rejectedHandler(config));
        builder.getBeanDefinition().setPrimary(config.isPrimary());
        registry.registerBeanDefinition(beanName, builder.getBeanDefinition());

        appliedQueueCapacities.put(poolName, queue);
        log.info("[thread-pool] 注册线程池 Bean [{}]: core={}, max={}, queue={}", beanName, core, max, queue);
    }

    @Override
    public void onApplicationEvent(ApplicationEvent event) {
        if (event instanceof EnvironmentChangeEvent environmentChangeEvent) {
            onEnvironmentChange(environmentChangeEvent);
        } else if (event instanceof ApplicationReadyEvent) {
            bindMetricsOnReady();
        }
    }

    private void onEnvironmentChange(EnvironmentChangeEvent event) {
        if (event.getKeys() == null
                || event.getKeys().stream().noneMatch(key -> key.startsWith(PREFIX))) {
            return;
        }

        DynamicThreadPoolProperties properties = bind();
        if (!properties.isEnabled()) {
            log.info("[thread-pool] 配置已关闭，运行中的线程池保持不变（重启后不再注册）");
            return;
        }

        Map<String, DynamicThreadPoolProperties.PoolConfig> pools = properties.getPools();
        if (pools == null || pools.isEmpty()) {
            log.info("[thread-pool] 最新配置没有 pools，运行中的线程池保持原样");
            configuredPoolNames.clear();
            return;
        }

        pools.keySet().stream()
                .filter(name -> !configuredPoolNames.contains(name))
                .forEach(name -> log.warn("[thread-pool] 新增池 [{}] 运行期不注册，重启后生效", name));
        configuredPoolNames.stream()
                .filter(name -> !pools.containsKey(name))
                .forEach(name -> log.info("[thread-pool] 池 [{}] 已从配置移除，运行中的实例保留到重启", name));

        pools.forEach((poolName, config) -> {
            if (poolName == null || poolName.isBlank() || config == null) {
                return;
            }
            tune(poolName, config);
        });

        configuredPoolNames.clear();
        configuredPoolNames.addAll(pools.keySet());
    }

    private void tune(String poolName, DynamicThreadPoolProperties.PoolConfig config) {
        String beanName = beanName(poolName);
        Object bean = resolve(poolName, beanName);
        if (bean == null) {
            log.warn("[thread-pool] 未找到池 [{}] 对应的 Bean [{}]，跳过调参", poolName, beanName);
            return;
        }

        int core = core(config);
        int max = max(core, config);
        int keepAlive = keepAlive(config);
        ThreadPoolExecutor target;

        if (bean instanceof ThreadPoolTaskExecutor executor) {
            int oldCore = executor.getCorePoolSize();
            int oldMax = executor.getMaxPoolSize();

            // 先抬 max，避免 core > 当前 max 时 setCorePoolSize 抛 IllegalArgumentException
            executor.setMaxPoolSize(Math.max(max, oldCore));
            executor.setCorePoolSize(core);
            executor.setMaxPoolSize(max);
            executor.setKeepAliveSeconds(keepAlive);

            log.info("[thread-pool] 调整 [{}]: core {}->{}, max {}->{}, active={}, queue={}",
                    beanName, oldCore, core, oldMax, max,
                    executor.getActiveCount(), executor.getThreadPoolExecutor().getQueue().size());
            target = executor.getThreadPoolExecutor();
        } else if (bean instanceof ThreadPoolExecutor executor) {
            int oldCore = executor.getCorePoolSize();
            int oldMax = executor.getMaximumPoolSize();

            executor.setMaximumPoolSize(Math.max(max, oldCore));
            executor.setCorePoolSize(core);
            executor.setMaximumPoolSize(max);
            executor.setKeepAliveTime(keepAlive, TimeUnit.SECONDS);

            log.info("[thread-pool] 调整 [{}]: core {}->{}, max {}->{}, active={}, queue={}",
                    beanName, oldCore, core, oldMax, max,
                    executor.getActiveCount(), executor.getQueue().size());
            target = executor;
        } else {
            log.warn("[thread-pool] Bean [{}] 类型为 {}，不是线程池，跳过调参",
                    beanName, bean.getClass().getName());
            return;
        }

        Integer appliedQueue = appliedQueueCapacities.get(poolName);
        if (appliedQueue != null && appliedQueue != queue(config)) {
            log.warn("[thread-pool] [{}] 队列容量 {}->{} 不支持运行时调整，已忽略（重启生效）",
                    beanName, appliedQueue, queue(config));
        }

        metrics.bind(poolName, target);
    }

    /**
     * 启动完成后统一绑定指标；此时所有线程池 Bean 都已初始化。
     */
    private void bindMetricsOnReady() {
        configuredPoolNames.forEach(this::bindMetrics);
    }

    private void bindMetrics(String poolName) {
        Object bean = resolve(poolName, beanName(poolName));
        if (bean == null) {
            return;
        }
        ThreadPoolExecutor executor = unwrap(bean);
        if (executor != null) {
            metrics.bind(poolName, executor);
        }
    }

    private ThreadPoolExecutor unwrap(Object bean) {
        if (bean instanceof ThreadPoolTaskExecutor taskExecutor) {
            return taskExecutor.getThreadPoolExecutor();
        }
        if (bean instanceof ThreadPoolExecutor executor) {
            return executor;
        }
        return null;
    }

    /**
     * 优先拿 {@code <name>Executor}，兼容业务直接把 Bean 命名成池名的写法。
     */
    private Object resolve(String poolName, String beanName) {
        Object bean = getBeanQuietly(beanName);
        if (bean != null) {
            return bean;
        }
        return beanName.equals(poolName) ? null : getBeanQuietly(poolName);
    }

    private Object getBeanQuietly(String beanName) {
        if (applicationContext == null || !applicationContext.containsBean(beanName)) {
            return null;
        }
        try {
            return applicationContext.getBean(beanName);
        } catch (BeansException e) {
            log.warn("[thread-pool] 获取 Bean [{}] 失败: {}", beanName, e.getMessage());
            return null;
        }
    }

    private DynamicThreadPoolProperties bind() {
        if (environment == null) {
            return new DynamicThreadPoolProperties();
        }
        return Binder.get(environment)
                .bind(PREFIX, Bindable.of(DynamicThreadPoolProperties.class))
                .orElseGet(DynamicThreadPoolProperties::new);
    }

    private String beanName(String poolName) {
        return poolName.endsWith(EXECUTOR_SUFFIX) ? poolName : poolName + EXECUTOR_SUFFIX;
    }

    private int core(DynamicThreadPoolProperties.PoolConfig config) {
        return Math.max(1, config.getCoreSize());
    }

    private int max(int core, DynamicThreadPoolProperties.PoolConfig config) {
        return Math.max(core, config.getMaxSize());
    }

    private int queue(DynamicThreadPoolProperties.PoolConfig config) {
        return Math.max(0, config.getQueueCapacity());
    }

    private int keepAlive(DynamicThreadPoolProperties.PoolConfig config) {
        return Math.max(0, config.getKeepAliveSeconds());
    }

    private int awaitTermination(DynamicThreadPoolProperties.PoolConfig config) {
        return Math.max(0, config.getAwaitTerminationSeconds());
    }

    private RejectedExecutionHandler rejectedHandler(DynamicThreadPoolProperties.PoolConfig config) {
        DynamicThreadPoolProperties.RejectedExecutionPolicy policy = config.getRejectedExecutionPolicy();
        if (policy == null) {
            policy = DynamicThreadPoolProperties.RejectedExecutionPolicy.CALLER_RUNS;
        }
        return switch (policy) {
            case ABORT -> new ThreadPoolExecutor.AbortPolicy();
            case DISCARD -> new ThreadPoolExecutor.DiscardPolicy();
            case DISCARD_OLDEST -> new ThreadPoolExecutor.DiscardOldestPolicy();
            case CALLER_RUNS -> new ThreadPoolExecutor.CallerRunsPolicy();
        };
    }

    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) {
        // 只注册 BeanDefinition，不修改已有 Bean
    }

    @Override
    public void setEnvironment(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void setApplicationContext(ApplicationContext applicationContext) {
        this.applicationContext = applicationContext;
    }

    @Override
    public int getOrder() {
        // 必须晚于 ConfigurationClassPostProcessor，才能看到业务 @Bean 的 BeanDefinition
        return Ordered.LOWEST_PRECEDENCE;
    }
}

package com.youyu.starter.autoconfigure.mq;

import com.youyu.common.util.JacksonJsonUtil;
import com.youyu.framework.cache.lock.DistributedLock;
import com.youyu.framework.mq.adapter.MqConsumerAdapter;
import com.youyu.framework.mq.adapter.MqProducerAdapter;
import com.youyu.framework.mq.adapter.impl.*;
import com.youyu.framework.mq.compensation.application.service.MessageCompensationService;
import com.youyu.framework.mq.compensation.domain.repository.MessageCompensationAdminRepository;
import com.youyu.framework.mq.compensation.domain.repository.MessageCompensationRepository;
import com.youyu.framework.mq.config.YouYuMqProperties;
import com.youyu.framework.mq.consumer.MqConsumerScanner;
import com.youyu.framework.mq.core.handler.ConsumeFailHandler;
import com.youyu.framework.mq.enhancer.*;
import com.youyu.framework.mq.enhancer.dlq.DeadLetterRepository;
import com.youyu.framework.mq.metrics.MqBacklogMetrics;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.*;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * YouYu MQ 组件自动配置
 * <p>
 * 默认 backend = log_only（零依赖，只打日志），切 rocketmq / redis_stream 需显式配置。
 * <p>
 * 装配顺序：
 * 1. Properties 加载
 * 2. 按 backend 条件装配对应适配器
 * 3. 装配能力增强组件（DelayDispatcher / RetryEnhancer / DLQ / 幂等）
 * 4. 装配 DefaultYouYuMqTemplate（统一生产者入口）
 * 5. 装配 MqConsumerScanner（扫描 @MqConsumer 注册消费者）
 */
@Slf4j
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "youyu.mq.enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(YouYuMqProperties.class)
public class YouYuMqAutoConfiguration {

    // ==================== RocketMQ 适配器 ====================
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(RocketMQTemplate.class)
    @ConditionalOnProperty(name = "youyu.mq.backend", havingValue = "rocketmq")
    static class RocketMqAdapterConfiguration {
        @Bean
        @ConditionalOnBean(RocketMQTemplate.class)
        public RocketMqProducerAdapter rocketMqProducerAdapter(RocketMQTemplate template) {
            return new RocketMqProducerAdapter(template);
        }

        @Bean
        public RocketMqConsumerAdapter rocketMqConsumerAdapter(org.springframework.core.env.Environment env) {
            return new RocketMqConsumerAdapter(env);
        }
    }

    // ==================== Redis Stream 适配器（可独立于 RocketMQ 存在） ====================
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(StringRedisTemplate.class)
    @ConditionalOnProperty(name = "youyu.mq.backend", havingValue = "redis_stream")
    static class RedisStreamAdapterConfiguration {
        @Bean
        public RedisStreamProducerAdapter redisStreamProducerAdapter(StringRedisTemplate redisTemplate) {
            return new RedisStreamProducerAdapter(redisTemplate);
        }

        @Bean
        public RedisStreamConsumerAdapter redisStreamConsumerAdapter(StringRedisTemplate redisTemplate,
                                                                    org.springframework.core.env.Environment env) {
            String appName = env.getProperty("spring.application.name", "youyu");
            return new RedisStreamConsumerAdapter(redisTemplate, appName);
        }
    }

    // ==================== LogOnly 适配器（无 Redis 兜底，零依赖） ====================
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "youyu.mq.backend", havingValue = "log_only", matchIfMissing = true)
    static class LogOnlyAdapterConfiguration {
        @Bean
        public LogOnlyProducerAdapter logOnlyProducerAdapter() {
            return new LogOnlyProducerAdapter();
        }

        @Bean
        public LogOnlyConsumerAdapter logOnlyConsumerAdapter() {
            return new LogOnlyConsumerAdapter();
        }
    }

    // ==================== 能力增强层 ====================
    @Bean
    @ConditionalOnBean(StringRedisTemplate.class)
    public DelayMessageDispatcher delayMessageDispatcher(StringRedisTemplate redisTemplate,
                                                         ObjectProvider<DistributedLock> lockProvider,
                                                         ObjectProvider<MqProducerAdapter> producerProvider,
                                                         YouYuMqProperties properties,
                                                         MqBacklogMetrics metrics,
                                                         ObjectProvider<DeadLetterService> dlqProvider) {
        return new DelayMessageDispatcher(redisTemplate, lockProvider.getIfAvailable(),
                properties, producerProvider, metrics, dlqProvider);
    }

    @Bean
    public MessageConverter messageConverter(ObjectProvider<JsonMapper> objectMapperProvider) {
        // 服务没引 spring-boot-starter-web 时容器里不会有 JsonMapper Bean，用统一配置兜底
        JsonMapper mapper = objectMapperProvider.getIfAvailable();
        if (mapper == null) {
            mapper = JacksonJsonUtil.applyDefaults(JsonMapper.builder()).build();
        }
        return new MessageConverter(mapper);
    }

    @Bean
    public RetryEnhancer retryEnhancer(ObjectProvider<DelayMessageDispatcher> dispatcherProvider,
                                        MqBacklogMetrics metrics,
                                        ObjectProvider<DeadLetterService> dlqProvider,
                                        ObjectProvider<ConsumeFailHandler> failHandlerProvider) {
        return new RetryEnhancer(dispatcherProvider, metrics, dlqProvider, failHandlerProvider);
    }

    @Bean
    @ConditionalOnBean(StringRedisTemplate.class)
    public IdempotentInterceptor idempotentInterceptor(StringRedisTemplate redisTemplate,
                                                        YouYuMqProperties properties, Environment environment) {
        return new IdempotentInterceptor(redisTemplate, properties,
                environment.getProperty("spring.application.name", "youyu"));
    }

    // ==================== 生产者 Template ====================
    @Bean
    public DefaultYouYuMqTemplate defaultYouYuMqTemplate(ObjectProvider<MqProducerAdapter> adapterProvider,
                                                          YouYuMqProperties properties,
                                                          MessageConverter converter,
                                                          ObjectProvider<DelayMessageDispatcher> delayDispatcherProvider,
                                                          ObjectProvider<MessageCompensationRepository> compensationRepoProvider,
                                                          ObjectProvider<MessageCompensationService> compensationServiceProvider,
                                                          ObjectProvider<MeterRegistry> meterRegistryProvider,
                                                          Environment environment) {
        MqProducerAdapter adapter = requireAdapter(adapterProvider, properties, "生产者");
        return new DefaultYouYuMqTemplate(adapter, converter, delayDispatcherProvider, compensationRepoProvider,
                compensationServiceProvider,
                environment.getProperty("spring.application.name", "unknown"),
                environment.getProperty("youyu.mq.compensation.max-retry-count", Integer.class, 3),
                meterRegistryProvider.getIfAvailable());
    }

    // ==================== 消费者扫描器 ====================
    @Bean
    public MqConsumerScanner mqConsumerScanner(ObjectProvider<MqConsumerAdapter> adapterProvider,
                                                YouYuMqProperties properties,
                                                RetryEnhancer retryEnhancer,
                                                ObjectProvider<IdempotentInterceptor> idempotentProvider,
                                                ObjectProvider<MeterRegistry> meterRegistryProvider) {
        MqConsumerAdapter adapter = requireAdapter(adapterProvider, properties, "消费者");
        return new MqConsumerScanner(adapter, retryEnhancer, idempotentProvider.getIfAvailable(),
                meterRegistryProvider.getIfAvailable());
    }

    /**
     * 获取当前 backend 对应的适配器，缺失时直接启动失败。
     * <p>
     * 配置值与已实现的后端不一致（例如 {@code youyu.mq.backend=kafka}，枚举存在但无实现）
     * 或无对应条件装配时，必须显式报错——否则消费者静默跳过、消息无人消费，属于线上事故。
     */
    private static <T> T requireAdapter(ObjectProvider<T> provider, YouYuMqProperties properties, String role) {
        T adapter = provider.getIfAvailable();
        if (adapter == null) {
            String msg = "youyu.mq.backend=" + properties.getBackend()
                    + " 没有对应的 MQ " + role + "适配器，请检查配置（可选：rocketmq / redis_stream / log_only）";
            log.error(msg);
            throw new IllegalStateException(msg);
        }
        return adapter;
    }

    // ==================== 补偿/死信积压指标 ====================
    /**
     * MQ 积压指标（{@code yy_mq_compensation_pending} / {@code yy_mq_dead_letter}）。
     * <p>
     * 无条件注册：内部用 ObjectProvider 惰性取仓储，任一仓储未装配时对应 Gauge 不采集；
     * 未装配 Actuator（无 MeterRegistry）时 bindTo 不会被调用，查询也不会启动。
     */
    @Bean
    @ConditionalOnMissingBean(MqBacklogMetrics.class)
    public MqBacklogMetrics mqBacklogMetrics(
            ObjectProvider<MessageCompensationAdminRepository> compensationRepoProvider,
            ObjectProvider<DeadLetterRepository> deadLetterRepoProvider,
            Environment environment) {
        return new MqBacklogMetrics(compensationRepoProvider, deadLetterRepoProvider,
                environment.getProperty("spring.application.name", "unknown"));
    }
}

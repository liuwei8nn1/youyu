package com.youyu.framework.mq.consumer;

import com.youyu.framework.mq.adapter.MqConsumerAdapter;
import com.youyu.framework.mq.adapter.MqMessageListener;
import com.youyu.framework.mq.core.YouYuMqMessage;
import com.youyu.framework.mq.core.annotation.MqConsumer;
import com.youyu.framework.mq.core.annotation.MqHandler;
import com.youyu.framework.mq.core.context.MqMessageContext;
import com.youyu.framework.mq.core.context.MqTraceSupport;
import com.youyu.framework.mq.enhancer.MessageConverter;
import com.youyu.framework.mq.enhancer.IdempotentInterceptor;
import com.youyu.framework.mq.enhancer.IdempotentInterceptor.Claim;
import com.youyu.framework.mq.enhancer.RetryEnhancer;
import com.youyu.framework.mq.enhancer.RetryPolicy;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import jakarta.annotation.Nullable;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.context.EmbeddedValueResolverAware;
import org.springframework.util.ReflectionUtils;
import org.springframework.util.StringValueResolver;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Type;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * MQ 消费者扫描器
 * <p>
 * SmartInitializingSingleton：所有单例 Bean 初始化完成后扫描 {@code @MqConsumer + @MqHandler}。
 * 一个 {@link MqConsumer} 类（一个消费组）可以写多个 {@link MqHandler} 方法（订阅不同 topic/tag），
 * 每个方法独立注册一个订阅。为每个订阅创建 MqMessageListener（内部串联 TraceId → 幂等 → 业务 Handler → RetryEnhancer），
 * 然后通过对应 MqConsumerAdapter.start() 启动监听。
 */
@Slf4j
public class MqConsumerScanner implements SmartInitializingSingleton, ApplicationContextAware, EmbeddedValueResolverAware {

    private ApplicationContext applicationContext;
    private StringValueResolver valueResolver;
    private final MqConsumerAdapter adapter;
    private final RetryEnhancer retryEnhancer;
    @Nullable private final IdempotentInterceptor idempotentInterceptor;
    /**
     * 可选的指标注册中心：未装配 Actuator 时为 null，指标静默降级为不采集。
     * 指标口径：{@code mq.consume.duration}（耗时，topic/group 标签，带固定 SLO 直方图桶供 P95 聚合）
     * + {@code mq.consume.fail}（失败次数），Prometheus 暴露为
     * {@code mq_consume_duration_*} / {@code mq_consume_fail_total}。
     */
    @Nullable private final MeterRegistry meterRegistry;
    /** MessageConverter 懒拿，避免循环依赖 */
    private MessageConverter converter;

    public MqConsumerScanner(MqConsumerAdapter adapter,
                              RetryEnhancer retryEnhancer,
                              @Nullable IdempotentInterceptor idempotentInterceptor,
                              @Nullable MeterRegistry meterRegistry) {
        this.adapter = adapter;
        this.retryEnhancer = retryEnhancer;
        this.idempotentInterceptor = idempotentInterceptor;
        this.meterRegistry = meterRegistry;
    }

    @Override
    public void setEmbeddedValueResolver(StringValueResolver resolver) {
        this.valueResolver = resolver;
    }

    private MessageConverter getConverter() {
        if (converter == null) {
            converter = applicationContext.getBean(MessageConverter.class);
        }
        return converter;
    }

    @Override
    public void setApplicationContext(ApplicationContext applicationContext) throws BeansException {
        this.applicationContext = applicationContext;
    }

    @Override
    public void afterSingletonsInstantiated() {
        Map<String, Object> consumerBeans = applicationContext.getBeansWithAnnotation(MqConsumer.class);
        if (consumerBeans.isEmpty()) {
            log.debug("===========>>>>>>> 未发现 @MqConsumer 注解的 Bean，跳过消费者注册");
            return;
        }

        for (Map.Entry<String, Object> entry : consumerBeans.entrySet()) {
            String beanName = entry.getKey();
            Object bean = entry.getValue();
            MqConsumer consumerAnn = bean.getClass().getAnnotation(MqConsumer.class);

            // 找该类全部 @MqHandler 方法（一个类可订阅多个 topic/tag）
            List<Method> handlerMethods = findHandlerMethods(bean.getClass());
            if (handlerMethods.isEmpty()) {
                log.warn("@MqConsumer Bean {} 没有 @MqHandler 方法，跳过", beanName);
                continue;
            }

            for (Method handlerMethod : handlerMethods) {
                MqHandler handlerAnn = handlerMethod.getAnnotation(MqHandler.class);
                registerConsumer(bean, handlerMethod, consumerAnn, handlerAnn);
            }
        }
    }

    /** 收集一个 @MqConsumer 类的全部 @MqHandler 方法（含父类方法），每个方法对应一个订阅 */
    private List<Method> findHandlerMethods(Class<?> clazz) {
        List<Method> handlerMethods = new ArrayList<>();
        Method[] methods = ReflectionUtils.getAllDeclaredMethods(clazz);
        for (Method m : methods) {
            if (m.isAnnotationPresent(MqHandler.class)) {
                m.setAccessible(true);
                handlerMethods.add(m);
            }
        }
        return handlerMethods;
    }

    private void registerConsumer(Object bean, Method handlerMethod, MqConsumer ann, MqHandler handlerAnn) {

        // @MqConsumer.retry=false 时：不重试，直接走 failStrategy 的非重试分支。
        // 通过 maxAttempts=0 让 RetryPolicy.canRetry() 恒为 false（最小侵入，不改 RetryEnhancer 签名）。
        int maxAttempts = ann.retry() ? ann.maxRetryAttempts() : 0;
        RetryPolicy retryPolicy = new RetryPolicy(
                maxAttempts,
                ann.retryInitialIntervalMs(),
                ann.retryMultiplier(),
                ann.retryMaxIntervalMs()
        );

        boolean batchMode = ann.batchSize() > 0;

        String group = resolve(ann.group());
        String topic = resolve(handlerAnn.topic());
        String tag = resolve(handlerAnn.tag());

        // 解析 Handler 参数类型
        // 单条消费：payloadType = 业务类
        // 批量消费：payloadType = List<T> 里的 T
        Class<?> payloadType = resolvePayloadType(handlerMethod, batchMode);

        // 每个订阅只注册一次指标（topic/group 固定），消息处理时零查找开销
        Timer consumeTimer = null;
        Counter consumeFailCounter = null;
        if (meterRegistry != null) {
            // 跨实例的 P95 只能用直方图聚合（客户端分位不可合并），这里钉死桶边界：
            // 各服务/实例的 le 必须一致，否则 sum by (le) 之后 histogram_quantile 会失真。
            // 注意不要叠加 publishPercentileHistogram()：它会把 Micrometer 默认的 ~68 个指数桶
            // 一起导出（实测共 76 个 le），而这里只要 7 个 SLO 边界（+Inf 共 8 个）。
            consumeTimer = Timer.builder("mq.consume.duration")
                    .description("MQ 消费处理耗时")
                    .tag("topic", topic)
                    .tag("group", group)
                    .serviceLevelObjectives(
                            Duration.ofMillis(10),
                            Duration.ofMillis(25),
                            Duration.ofMillis(50),
                            Duration.ofMillis(100),
                            Duration.ofMillis(200),
                            Duration.ofMillis(500),
                            Duration.ofSeconds(1))
                    .register(meterRegistry);
            consumeFailCounter = Counter.builder("mq.consume.fail")
                    .description("MQ 消费失败次数（交给重试/死信链路的异常）")
                    .tag("topic", topic)
                    .tag("group", group)
                    .register(meterRegistry);
        }
        Timer finalConsumeTimer = consumeTimer;
        Counter finalConsumeFailCounter = consumeFailCounter;

        MqMessageListener listener = new MqMessageListener() {

            // 单条处理（单条消费 + 批量内部 fallback 到逐条）
            @Override
            public void onMessage(YouYuMqMessage message, MqMessageContext ctx) {
                MqTraceSupport.restoreTraceId(message);
                Timer.Sample sample = finalConsumeTimer != null ? Timer.start(meterRegistry) : null;
                try {
                    Claim claim = idempotentInterceptor != null && ann.idempotent()
                            ? idempotentInterceptor.claim(message, group) : Claim.BYPASS;
                    if (!claim.completed() && !process(message, ctx, claim)) {
                        return;
                    }
                    // ACK 失败只交给底层重投，不能再次入重试队列。Redis Stream 需要原始 recordId。
                    ctx.ack();
                } finally {
                    if (sample != null) {
                        sample.stop(finalConsumeTimer);
                    }
                    MqTraceSupport.clearTraceId();
                }
            }

            private boolean process(YouYuMqMessage message, MqMessageContext ctx, Claim claim) {
                boolean completed = false;
                try {
                    handlerMethod.invoke(bean, extractSinglePayload(message, payloadType));
                    completed = true;
                } catch (Exception e) {
                    if (finalConsumeFailCounter != null) {
                        finalConsumeFailCounter.increment();
                    }
                    if (e instanceof InvocationTargetException && e.getCause() instanceof Error error) {
                        throw error;
                    }
                    Exception failure = e instanceof InvocationTargetException && e.getCause() instanceof Exception cause
                            ? cause : e;
                    completed = retryEnhancer.handleConsumeFailure(message, group, failure, ctx, ann.failStrategy(), retryPolicy);
                } finally {
                    if (idempotentInterceptor != null) {
                        idempotentInterceptor.finish(claim, completed);
                    }
                }
                return completed;
            }

            // 批量处理（batchSize > 0 时 adapter 会调此方法）
            @Override
            public void onBatch(List<YouYuMqMessage> messages, BatchContext batchCtx) {
                if (batchMode) {
                    MqTraceSupport.restoreTraceId(messages.isEmpty() ? null : messages.get(0));
                    Timer.Sample sample = finalConsumeTimer != null ? Timer.start(meterRegistry) : null;
                    try {
                        // ⚠️ 批量消费不做框架层逐条幂等（SETNX）：
                        // 批量是整批语义，框架在「整批原子成功」前无法正确标记单条幂等；
                        // 若处理前逐条 SETNX，整批失败底层原生重发时，已 SET 的消息会被误判「已消费」而跳过 → 消息丢失。
                        // 幂等责任完全交给业务 Handler（整批处理时自行按业务主键去重/幂等）。
                        List<Object> payloads = new ArrayList<>(messages.size());
                        for (YouYuMqMessage msg : messages) {
                            payloads.add(extractSinglePayload(msg, payloadType));
                        }
                        // 批量消费 → 业务 Handler 整体调用（参数是 List<T>）
                        handlerMethod.invoke(bean, payloads);
                        batchCtx.ackAll();
                    } catch (Exception e) {
                        if (finalConsumeFailCounter != null) {
                            finalConsumeFailCounter.increment();
                        }
                        // ⚠️ 批量重试语义 = 整批粒度：失败整批交给底层原生重试，不走框架 ZSet 重试/死信。
                        //  - Redis Stream：此处抛异常 → 当前批次处理失败 → 整批不 ACK 留在 Pending → Pending 扫描器整批重投
                        //  - RocketMQ：此处抛异常 → consumeBatch 捕获后返回 RECONSUME_LATER → 整批重发
                        // 为什么不用框架 ZSet 重试：框架重试是单条粒度（单 topic / 单 payload），
                        // 批量是整批语义，强行"取第一条重试"会让其余消息悬挂，且与 RocketMQ 原生整批重发语义冲突。
                        // 业务 Handler 必须幂等：底层整批重发时，本批已处理的部分会重复执行。
                        Throwable cause = e.getCause() != null ? e.getCause() : e;
                        if (cause instanceof RuntimeException re) {
                            throw re;
                        }
                        throw new RuntimeException(cause);
                    } finally {
                        if (sample != null) {
                            sample.stop(finalConsumeTimer);
                        }
                        MqTraceSupport.clearTraceId();
                    }
                } else {
                    // 非批量模式：逐条回调 onMessage
                    for (int i = 0; i < messages.size(); i++) {
                        onMessage(messages.get(i), batchCtx.nth(i));
                    }
                }
            }
        };

        adapter.start(topic, tag, group, listener, ann.concurrency(), ann.model(), ann.batchSize());
        log.info("注册 MQ 消费者：topic={}, tag={}, group={}, backend={}, bean={}, batchSize={}, payloadType={}",
                topic, tag, group, adapter.backend().name(), bean.getClass().getSimpleName(),
                ann.batchSize(), payloadType != null ? payloadType.getSimpleName() : "String");
    }

    private String resolve(String value) {
        if (valueResolver == null || value == null) {
            return value;
        }
        String resolved = valueResolver.resolveStringValue(value);
        return resolved != null ? resolved : value;
    }

    /**
     * 解析 Handler 方法的 payload 类型。
     * <ul>
     *   <li>单条消费：Handler 参数 T → payloadType = T（null 表示 String）</li>
     *   <li>批量消费：Handler 参数 List<T> → payloadType = T（用 ParameterizedType 反射取泛型）</li>
     *   <li>Handler 参数是 String → 返回 null，extractPayload 直接给原始 JSON</li>
     * </ul>
     */
    private Class<?> resolvePayloadType(Method handlerMethod, boolean batchMode) {
        Type[] paramTypes = handlerMethod.getGenericParameterTypes();
        if (paramTypes.length == 0) return null;
        Type firstParam = paramTypes[0];
        Class<?> firstRaw = handlerMethod.getParameterTypes()[0];

        // String / byte[] 不需要反序列化
        if (firstRaw == String.class || firstRaw == byte[].class) return null;

        if (batchMode) {
            // 批量消费：Handler 参数 List<T> → 取 T
            if (firstRaw != List.class) {
                log.warn("batchSize>0 但 Handler 参数不是 List<T>（实际：{}），回退单条消费", firstRaw.getSimpleName());
                return null;
            }
            // 反射取泛型参数 T
            if (firstParam instanceof java.lang.reflect.ParameterizedType pt) {
                Type arg = pt.getActualTypeArguments()[0];
                if (arg instanceof Class<?> c) return c;
            }
            return null;
        }
        return firstRaw;
    }

    /** 单条消息 → 业务对象（自动 JSON 反序列化；失败直接抛异常走失败处理，避免原始串被反射调用覆盖解析根因） */
    private Object extractSinglePayload(YouYuMqMessage message, Class<?> payloadType) {
        if (message instanceof YouYuMqMessage.StringPayload sp) {
            if (payloadType == null || payloadType == String.class) return sp.payload();
            try {
                return getConverter().fromJson(sp.payload(), payloadType);
            } catch (Exception e) {
                log.error("JSON 反序列化失败，topic={}, payloadType={}", message.topic(), payloadType.getSimpleName(), e);
                throw new IllegalStateException("MQ 消息反序列化失败: topic=" + message.topic()
                        + ", payloadType=" + payloadType.getSimpleName(), e);
            }
        }
        if (message instanceof YouYuMqMessage.BytesPayload bp) {
            if (payloadType == null || payloadType == byte[].class) return bp.payload();
            try {
                return getConverter().fromJson(new String(bp.payload()), payloadType);
            } catch (Exception e) {
                log.error("JSON 反序列化失败，topic={}", message.topic(), e);
                throw new IllegalStateException("MQ 消息反序列化失败: topic=" + message.topic()
                        + ", payloadType=" + payloadType.getSimpleName(), e);
            }
        }
        return null;
    }
}

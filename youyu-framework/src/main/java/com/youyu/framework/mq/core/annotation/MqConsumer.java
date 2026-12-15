package com.youyu.framework.mq.core.annotation;

import com.youyu.framework.mq.core.enums.ConsumeFailStrategy;
import com.youyu.framework.mq.core.enums.MessageModel;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标记一个类为 MQ 消费者（承载「消费组」级共享配置）。
 * <p>
 * 本注解只声明消费组相关的共享配置（group / concurrency / model / 重试幂等策略），
 * 一个类对应一个消费组。订阅哪个 topic/tag 由方法级的 {@link MqHandler} 声明，
 * 因此一个类可以写多个 {@link MqHandler} 方法、分别订阅不同的 topic/tag。
 * <p>
 * 框架会自动完成：
 * <ul>
 *   <li>TraceId 注入（发送端注入的 headers 会自动恢复到 MDC）</li>
 *   <li>幂等检查（默认开启，redis SETNX 防重）</li>
 *   <li>异常拦截 → 按 failStrategy 路由（框架重试 / DLQ / 交给底层 / 交给 Handler）</li>
 * </ul>
 * <p>
 * 使用示例：
 * <pre>{@code
 * @MqConsumer(group = "youyu_order", maxRetryAttempts = 3, concurrency = 2)
 * public class OrderConsumer {
 *
 *     @MqHandler(topic = "order-topic", tag = "create")
 *     public void handleCreate(CreateMessage msg) { ... }
 *
 *     @MqHandler(topic = "order-topic", tag = "cancel")
 *     public void handleCancel(CancelMessage msg) { ... }
 * }
 * }</pre>
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface MqConsumer {

    /** 消费者组名（框架会自动加应用名前缀防冲突） */
    String group();

    /** 消费模式：CLUSTERING（集群，默认）/ BROADCASTING（同组广播） */
    MessageModel model() default MessageModel.CLUSTERING;

    /**
     * 消费失败策略，默认 RETRY_AND_DLQ。
     * <ul>
     *   <li>{@link ConsumeFailStrategy#RETRY_AND_DLQ} — 框架重试 → 耗尽进死信表 → ACK</li>
     *   <li>{@link ConsumeFailStrategy#RETRY_AND_HANDLE} — 框架重试 → 耗尽交给 ConsumeFailHandler → ACK</li>
     *   <li>{@link ConsumeFailStrategy#RETRY_AND_REJECT} — 框架重试 → 耗尽抛异常给底层（RocketMQ/Redis Stream 自身重试或悬挂）</li>
     *   <li>{@link ConsumeFailStrategy#FAIL_HANDLE} — 不重试，直接交给 ConsumeFailHandler</li>
     * </ul>
     */
    ConsumeFailStrategy failStrategy() default ConsumeFailStrategy.RETRY_AND_DLQ;

    /**
     * 是否开启框架重试（true=框架走 ZSet 指数退避；false=直接走 failStrategy 的非重试分支）。
     * 生产上建议 true，本地调试可以关。
     */
    boolean retry() default true;

    /** 框架最大重试次数（不含首次消费）。failStrategy=RETRY_AND_* 时生效 */
    int maxRetryAttempts() default 5;

    /**
     * 首次重试延时（毫秒）。指数退避起点。
     * 默认 1000ms = 1s，之后每次 × retryMultiplier，封顶 retryMaxIntervalMs。
     */
    long retryInitialIntervalMs() default 1000;

    /** 重试延时指数。2 = 每次翻倍（1s → 2s → 4s → 8s → ...） */
    int retryMultiplier() default 2;

    /** 单次重试最大延时（毫秒），防止指数膨胀失控。默认 60000ms = 1min */
    long retryMaxIntervalMs() default 60_000;

    /**
     * 是否开启幂等检查（true=Redis 占位和完成标记防重复消费）。
     * 默认开启，业务已保证幂等可以关掉省 Redis 调用。
     * <p>
     * 注意：此开关<b>只对单条消费生效</b>。批量消费（{@link #batchSize()} &gt; 0）不做框架幂等，
     * 幂等责任交给业务 Handler（整批失败底层原生重发时，无法按单条语义做处理前 SETNX，做了反而会误丢消息）。
     */
    boolean idempotent() default true;

    /** 消费者线程并发度（RocketMQ 映射为 consumeThreadMin/Max；Redis Stream 映射为 Poll 线程数） */
    int concurrency() default 2;

    /**
     * 批量消费大小。0=单条消费；>0=批量消费，Handler 方法参数类型必须是 List&lt;T&gt;。
     * <p>
     * 批量消费语义 = 整批：成功整批 ACK，失败整批交给底层原生重试
     * （不启用框架 ZSet 重试/死信，也不启用框架幂等 {@link #idempotent()}），业务 Handler 必须自己保证幂等。
     */
    int batchSize() default 0;
}

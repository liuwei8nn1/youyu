package com.youyu.framework.mq.core.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标记一个方法为 MQ 消息处理入口（订阅级声明）。
 * <p>
 * 必须放在被 {@link MqConsumer} 标记的类上。一个 {@link MqConsumer} 类可以有多个 {@code @MqHandler} 方法，
 * 每个方法通过 {@link #topic()} / {@link #tag()} 订阅不同的 topic/tag。
 * <p>
 * 方法签名规则：
 * <ul>
 *   <li>单条消费（{@link MqConsumer#batchSize()}=0）：参数是业务消息对象（自动从 JSON 反序列化）</li>
 *   <li>批量消费（batchSize>0）：参数必须是 {@code List<T>}，T 是业务消息对象</li>
 *   <li>也可以直接写 String 参数，收到原始 JSON</li>
 * </ul>
 * <p>
 * 抛出任意异常 → 触发框架消费失败流程（幂等检查、failStrategy、重试/DLQ）。
 * 正常返回 = 消费成功 → ACK。
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface MqHandler {

    /** 订阅的 topic（纯 topic，不要拼 tag） */
    String topic();

    /** 订阅的 tag（消息子分类。空串=订阅该 topic 下所有 tag；RocketMQ 原生 broker 端过滤；其他底层应用层过滤） */
    String tag() default "";
}

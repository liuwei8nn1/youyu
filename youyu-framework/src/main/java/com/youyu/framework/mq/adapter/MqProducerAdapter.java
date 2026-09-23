package com.youyu.framework.mq.adapter;

import com.youyu.framework.mq.core.MqBackend;
import com.youyu.framework.mq.core.YouYuMqMessage;

/**
 * MQ 生产者适配器 — 底层可插拔。
 * <p>
 * 三个路由概念独立：topic（一级分类）/ tag（二级过滤）/ key（业务标识/分区键）。
 * 各底层实现负责把 tag/key 映射到自己的原生能力上：
 * <ul>
 *   <li>RocketMQ — tag → {@code Message.setTag()}；key → {@code Message.setKeys()}</li>
 *   <li>Kafka   — tag → headers["__tag__"] + 应用过滤；key → partition key</li>
 *   <li>Redis Stream — tag → headers["__tag__"] + 应用过滤；key → headers["__key__"]（Stream 本身按添加顺序有序）</li>
 * </ul>
 */
public interface MqProducerAdapter {

    /**
     * 发送消息到底层（内部决定是立即 send 还是写 DelayMessageDispatcher）。
     *
     * @param message  消息体
     * @param tag      消息标签（RocketMQ 原生 broker 端过滤；其他底层写 headers）
     * @param key      业务唯一标识 / 分区键 / 局部有序（可留空）
     */
    void doSend(YouYuMqMessage message, String tag, String key);

    /** 适配器标识 */
    MqBackend backend();
}

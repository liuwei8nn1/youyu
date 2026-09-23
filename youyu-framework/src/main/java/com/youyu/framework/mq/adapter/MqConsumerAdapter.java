package com.youyu.framework.mq.adapter;

import com.youyu.framework.mq.core.MqBackend;
import com.youyu.framework.mq.core.enums.MessageModel;

/**
 * MQ 消费者适配器 — 底层可插拔。
 * <p>
 * tag 处理：
 * <ul>
 *   <li>RocketMQ — 订阅时传 tag，broker 端原生过滤</li>
 *   <li>Redis Stream / Kafka — 消费端收到后应用层过滤（headers["__tag__"]）</li>
 *   <li>tag 为空（{@code ""}）= 订阅所有 tag</li>
 * </ul>
 */
public interface MqConsumerAdapter {

    /**
     * 启动监听。
     *
     * @param topic      纯 topic（不要拼 tag）
     * @param tag        消息标签（空串 = 订阅所有 tag；RocketMQ 原生过滤，其他底层应用层过滤）
     * @param group      消费者组
     * @param listener   消息回调
     * @param concurrency 线程并发度
     * @param model      消费模式（CLUSTERING / BROADCASTING）
     * @param batchSize  批量消费大小。0=单条消费；>0 时底层按批拉取并回调 {@link MqMessageListener#onBatch}
     */
    void start(String topic, String tag, String group, MqMessageListener listener, int concurrency,
               MessageModel model, int batchSize);

    /** 停止监听 */
    void stop();

    /** 手动 ACK */
    void ack(String topic, String group, String messageId);

    /** 手动 NACK（交给底层原生重试） */
    void nack(String topic, String group, String messageId);

    /** 适配器标识 */
    MqBackend backend();
}

package com.youyu.framework.mq.adapter.impl;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.apache.rocketmq.client.consumer.DefaultMQPushConsumer;
import org.apache.rocketmq.client.consumer.listener.ConsumeConcurrentlyStatus;
import org.apache.rocketmq.client.consumer.listener.MessageListenerConcurrently;
import org.apache.rocketmq.common.consumer.ConsumeFromWhere;
import org.apache.rocketmq.common.message.MessageExt;
import org.springframework.core.env.Environment;

import com.youyu.framework.mq.adapter.MqConsumerAdapter;
import com.youyu.framework.mq.adapter.MqMessageListener;
import com.youyu.framework.mq.core.MqBackend;
import com.youyu.framework.mq.core.YouYuMqMessage;
import com.youyu.framework.mq.core.context.MqMessageContext;
import com.youyu.framework.mq.core.enums.ConsumeFailStrategy;
import com.youyu.framework.mq.core.enums.MessageModel;

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;

/**
 * RocketMQ 消费者适配器。
 * <p>
 * tag 处理：直接用 RocketMQ 原生 broker 端过滤——{@code subscribe(topic, tagExpression)}。
 * 空 tag → {@code subscribe(topic, "*")} 订阅所有；单 tag → {@code subscribe(topic, "tagA")}；
 * 多 tag（框架后续扩展）→ 用 {@code "tagA||tagB||tagC"} 格式。
 */
@Slf4j
public class RocketMqConsumerAdapter implements MqConsumerAdapter {

    private final Map<String, DefaultMQPushConsumer> runningConsumers = new ConcurrentHashMap<>();
    private final String nameServer;
    private final String applicationName;

    public RocketMqConsumerAdapter(Environment env) {
        // 兼容两种配置 key：rocketmq.name-server 和 rocketmq.namesrv-addr
        String ns = env.getProperty("rocketmq.name-server");
        if (ns == null || ns.isBlank()) {
            ns = env.getProperty("rocketmq.namesrv-addr", "127.0.0.1:9876");
        }
        this.nameServer = ns;
        this.applicationName = env.getProperty("spring.application.name", "youyu");
    }

    @Override
    public void start(String topic, String tag, String group, MqMessageListener listener,
                      int concurrency, MessageModel model, int batchSize) {
        // key 拼上 tag：同一个 topic+group 可以注册不同 tag 的 consumer，互不冲突
        String fullGroup = applicationName + "_" + group;
        String subscriptionKey = topic + "|" + (tag != null ? tag : "") + "|" + fullGroup;
        if (runningConsumers.containsKey(subscriptionKey)) {
            return;
        }

        try {
            DefaultMQPushConsumer consumer = new DefaultMQPushConsumer(fullGroup);
            consumer.setNamesrvAddr(nameServer);
            consumer.setConsumeFromWhere(ConsumeFromWhere.CONSUME_FROM_LAST_OFFSET);
            consumer.setConsumeThreadMin(Math.max(concurrency, 2));
            consumer.setConsumeThreadMax(Math.max(concurrency * 2, 4));
            // 批量消费：一次拉 batchSize 条交给 Handler
            if (batchSize > 0) {
                consumer.setConsumeMessageBatchMaxSize(batchSize);
            }

            // ⚠️ tag 透传——RocketMQ 原生 broker 端过滤
            String tagExpression = (tag == null || tag.isEmpty()) ? "*" : tag;
            consumer.subscribe(topic, tagExpression);

            // MessageModel 透传（全限定名避免同名冲突）
            switch (model) {
                case BROADCASTING -> consumer.setMessageModel(
                        org.apache.rocketmq.remoting.protocol.heartbeat.MessageModel.BROADCASTING);
                default -> consumer.setMessageModel(
                        org.apache.rocketmq.remoting.protocol.heartbeat.MessageModel.CLUSTERING);
            }

            consumer.registerMessageListener((MessageListenerConcurrently) (msgs, context) -> {
                if (batchSize > 0) {
                    // 批量模式：一次拉到的 msgs 整体交给 onBatch（重试粒度=整批）
                    return consumeBatch(msgs, listener);
                }
                // 单条模式：逐条 onMessage
                boolean hasError = false;
                for (MessageExt ext : msgs) {
                    try {
                        processOne(ext, listener);
                    } catch (Exception ex) {
                        // RETRY_AND_REJECT 策略：让异常透传到 RocketMQ，触发其自身重试
                        hasError = true;
                        log.warn("RocketMQ 单条消息消费异常，返回 RECONSUME_LATER 让底层重试：topic={}, tag={}, msgId={}",
                                ext.getTopic(), ext.getTags(), ext.getMsgId(), ex);
                    }
                }
                return hasError
                        ? ConsumeConcurrentlyStatus.RECONSUME_LATER
                        : ConsumeConcurrentlyStatus.CONSUME_SUCCESS;
            });

            consumer.start();
            runningConsumers.put(subscriptionKey, consumer);
            log.info("RocketMQ 消费者启动：topic={}, tag={}, group={}, concurrency={}, model={}, batchSize={}",
                    topic, tagExpression, fullGroup, concurrency, model, batchSize);
        } catch (Exception e) {
            // 订阅启动失败向上抛：消费者没起来，服务继续跑会「注册成功但实际不消费」，
            // 消费失败计数也不会增长，比启动失败更难发现。
            log.error("RocketMQ 消费者启动失败：topic={}, tag={}, group={}", topic, tag, fullGroup, e);
            throw new IllegalStateException("RocketMQ 消费者启动失败：topic=" + topic + ", group=" + fullGroup, e);
        }
    }

    /**
     * 批量消费：把一次推送的整批消息交给 listener.onBatch。
     * <p>
     * RocketMQ 的 ListenerConcurrently 是整批粒度（要么整批 ack、要么整批重发），
     * 所以框架批量消费的重试粒度也是整批——业务 Handler 必须幂等。
     * onBatch 内部已 try-catch（框架 ZSet 重试 + 死信），正常返回即整批 ACK；
     * 只有 RETRY_AND_REJECT 耗尽抛异常时才交给 RocketMQ 原生重试。
     */
    private ConsumeConcurrentlyStatus consumeBatch(List<MessageExt> msgs, MqMessageListener listener) {
        List<YouYuMqMessage> messages = new ArrayList<>(msgs.size());
        List<MessageExt> matched = new ArrayList<>(msgs.size());
        for (MessageExt ext : msgs) {
            messages.add(buildMessage(ext));
            matched.add(ext);
        }
        try {
            listener.onBatch(messages, new RocketMqBatchContext(matched));
            return ConsumeConcurrentlyStatus.CONSUME_SUCCESS;
        } catch (Exception e) {
            log.warn("RocketMQ 批量消费异常，整批 RECONSUME_LATER：topic={}, size={}",
                    msgs.isEmpty() ? "unknown" : msgs.get(0).getTopic(), msgs.size(), e);
            return ConsumeConcurrentlyStatus.RECONSUME_LATER;
        }
    }

    private void processOne(MessageExt ext, MqMessageListener listener) {
        try {
            listener.onMessage(buildMessage(ext), new RocketMqContextImpl(ext));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    /** 解析 RocketMQ MessageExt → 框架消息（headers 里塞 tag/key 供消费端取用） */
    private YouYuMqMessage buildMessage(MessageExt ext) {
        Map<String, String> headers = new HashMap<>();
        if (ext.getProperties() != null) {
	        headers.putAll(ext.getProperties());
        }
        // RocketMQ 原生 tag 也塞进 headers，让消费端可以直接取
        if (ext.getTags() != null && !ext.getTags().isEmpty()) {
            headers.put(DefaultYouYuMqTemplate.HEADER_TAG, ext.getTags());
        }
        if (ext.getKeys() != null && !ext.getKeys().isEmpty()) {
            headers.put(DefaultYouYuMqTemplate.HEADER_KEY, ext.getKeys());
        }
        byte[] body = ext.getBody() != null ? ext.getBody() : new byte[0];
        return new YouYuMqMessage.StringPayload(
                ext.getMsgId(), ext.getTopic(), headers, new String(body));
    }

    @Override
    public void ack(String topic, String group, String messageId) {
        // RocketMQ onMessage 正常返回 = 隐式 ACK，此处空实现
    }

    @Override
    public void nack(String topic, String group, String messageId) {
        // RocketMQ onMessage 抛异常 = 隐式 NACK
    }

    @Override
    public MqBackend backend() {
        return MqBackend.ROCKETMQ;
    }

    @Override
    @PreDestroy
    public void stop() {
        for (Map.Entry<String, DefaultMQPushConsumer> entry : runningConsumers.entrySet()) {
            try {
                entry.getValue().shutdown();
            } catch (Exception e) {
                log.warn("关闭 RocketMQ consumer 异常：{}", entry.getKey(), e);
            }
        }
        runningConsumers.clear();
    }

    /** RocketMQ 原生 Context：writeToDlq 交给上层 RetryEnhancer */
    private static class RocketMqContextImpl implements MqMessageContext {
        private final MessageExt ext;
        RocketMqContextImpl(MessageExt ext) { this.ext = ext; }
        @Override
        public void ack() {
            /* RocketMQ 隐式 ACK */
        }
        @Override 
        public void nack() {
            /* RocketMQ 隐式 NACK */
        }
        @Override
        public void writeToDlq(Exception ex) {
            /* 交给 RetryEnhancer + DeadLetterService */
        }
        @Override
        public ConsumeFailStrategy failStrategy() {
            return null;
        }
        @Override
        public YouYuMqMessage originalMessage() {
            return null;
        }
    }

    /**
     * RocketMQ 批量 Context：整批 ACK 语义。
     * <p>
     * RocketMQ 的 ListenerConcurrently 是整批粒度，无法对单条消息独立 ack ——
     * 要么整批 CONSUME_SUCCESS，要么整批 RECONSUME_LATER。因此：
     * <ul>
     *   <li>{@link #nth(int)} 返回单条 Context 仅供幂等命中等场景走"跳过"逻辑用</li>
     *   <li>{@link #ackAll()} 是 no-op：真正的整批 ACK 由 ListenerConcurrently 返回 CONSUME_SUCCESS 隐式完成</li>
     * </ul>
     */
    private static class RocketMqBatchContext implements MqMessageListener.BatchContext {
        private final List<MessageExt> exts;
        RocketMqBatchContext(List<MessageExt> exts) { this.exts = exts; }
        @Override public MqMessageContext nth(int index) {
            return index < exts.size() ? new RocketMqContextImpl(exts.get(index)) : null;
        }
        @Override public void ackAll() {
            // RocketMQ 隐式整批 ACK，无需显式逐条 ack
        }
    }
}

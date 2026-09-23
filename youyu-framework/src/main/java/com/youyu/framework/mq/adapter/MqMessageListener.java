package com.youyu.framework.mq.adapter;

import com.youyu.framework.mq.core.YouYuMqMessage;
import com.youyu.framework.mq.core.context.MqMessageContext;

import java.util.List;

/**
 * MQ 消息回调接口。
 * <p>
 * 适配器拉到消息后交给此 listener 处理，listener 内可以是业务 Handler 调用
 * （由 MqConsumerScanner 自动组装）。
 */
public interface MqMessageListener {

    /** 单条消息处理 */
    void onMessage(YouYuMqMessage message, MqMessageContext context);

    /**
     * 批量消息处理（adapter 支持批量拉取时调用；默认实现为逐个回调 onMessage，供非批量模式兜底）。
     * <p>
     * RocketMQ 的 ListenerConcurrently.msgs 本身就是批量的；
     * Redis Stream XREADGROUP COUNT=N 也可以批量拉。
     * 业务 Handler 签名是 List&lt;T&gt;（batchSize&gt;0）时 ConsumerScanner 走整批逻辑：
     * 成功整批 ACK，失败整批交给底层原生重试，不做框架逐条幂等 / ZSet 重试。
     */
    default void onBatch(List<YouYuMqMessage> messages, BatchContext context) {
        for (int i = 0; i < messages.size(); i++) {
            onMessage(messages.get(i), context.nth(i));
        }
    }

    /**
     * 批量消费专用 Context：每条消息对应内部 NestedContext。
     * 设计成接口而不是直接传 MqMessageContext 列表，因为不同底层 ACK 语义不同
     * （RocketMQ 批量 ACK 是整体的；Redis Stream 每条独立 XACK）。
     */
    interface BatchContext {
        /** 返回第 n 条消息的独立 Context（用于单条 ACK）；下标越界返回 null */
        MqMessageContext nth(int index);
        /** 整批成功 ACK（适配 RocketMQ 整体 ACK 语义；默认逐条 ack 直到 nth 返回 null） */
        default void ackAll() {
            for (int i = 0; ; i++) {
                MqMessageContext ctx = nth(i);
                if (ctx == null) break;
                ctx.ack();
            }
        }
    }
}

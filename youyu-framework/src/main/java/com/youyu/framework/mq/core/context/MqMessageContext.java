package com.youyu.framework.mq.core.context;

import com.youyu.framework.mq.core.YouYuMqMessage;
import com.youyu.framework.mq.core.enums.ConsumeFailStrategy;

public interface MqMessageContext {
    /** 手动 ACK 当前消息 */
    void ack();
    /** 手动 NACK / reject 当前消息（交给底层原生重试） */
    void nack();
    /** 手动将当前消息写入死信表 */
    void writeToDlq(Exception exception);
    /** 获取当前消费者配置的重试策略 */
    ConsumeFailStrategy failStrategy();
    /** 获取原始消息 */
    YouYuMqMessage originalMessage();
}

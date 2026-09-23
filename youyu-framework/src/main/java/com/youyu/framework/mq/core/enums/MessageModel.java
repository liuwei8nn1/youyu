package com.youyu.framework.mq.core.enums;

public enum MessageModel {
    /** 竞争消费（默认）：同组内一条消息只被一个实例消费 */
    CLUSTERING,
    /** 广播消费：同组内每个实例都收到全部消息（仅 RocketMQ 原生支持） */
    BROADCASTING
}

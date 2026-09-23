package com.youyu.framework.mq.core.enums;

public enum ConsumeFailStrategy {
    /** 框架重试 → 耗尽后进死信表 → ACK（默认） */
    RETRY_AND_DLQ,
    /** 框架重试 → 耗尽后交给 ConsumeFailHandler → ACK */
    RETRY_AND_HANDLE,
    /** 框架重试 → 耗尽后 reject（交给底层原生处理） */
    RETRY_AND_REJECT,
    /** 框架完全不管重试，直接交给 ConsumeFailHandler */
    FAIL_HANDLE
}

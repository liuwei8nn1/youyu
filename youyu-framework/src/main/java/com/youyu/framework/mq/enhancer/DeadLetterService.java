package com.youyu.framework.mq.enhancer;

import com.youyu.framework.mq.core.YouYuMqMessage;

/**
 * 死信服务（弱引用占位，t3 阶段由具体实现替换）
 * <p>
 * RetryEnhancer 通过 ObjectProvider&lt;DeadLetterService&gt; 注入，
 * 若 t3 尚未提供实现则 getIfAvailable() 返回 null，RetryEnhancer 会降级为仅打 WARN 日志。
 */
public interface DeadLetterService {

    /**
     * 将失败消息写入死信存储
     *
     * @param message 原始消息
     * @param exception 最终导致失败的异常
     * @param finalRetryCount 最终已重试次数
     */
    void save(YouYuMqMessage message, Exception exception, int finalRetryCount);
}

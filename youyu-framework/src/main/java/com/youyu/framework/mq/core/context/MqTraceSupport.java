package com.youyu.framework.mq.core.context;

import com.youyu.framework.context.web.util.TraceIdGenerator;
import com.youyu.framework.mq.core.YouYuMqMessage;
import org.apache.logging.log4j.ThreadContext;

import java.util.HashMap;
import java.util.Map;

/**
 * MQ TraceId 自动透传工具
 * <p>
 * 发送时：从 ThreadContext 取 TraceId，注入 message.headers["X-Trace-Id"]
 * 消费时：从 message.headers 取 TraceId，写回 ThreadContext
 * 结束后：清理 ThreadContext
 */
public final class MqTraceSupport {

    public static final String HEADER_TRACE_ID = "X-Trace-Id";

    private MqTraceSupport() {}

    /** 发送时调用：获取当前线程 TraceId，放入 headers */
    public static Map<String, String> injectTraceId(Map<String, String> headers) {
        String traceId = TraceIdGenerator.getCurrentTraceIdOrGenerate();
        Map<String, String> result = headers != null ? new HashMap<>(headers) : new HashMap<>();
        result.put(HEADER_TRACE_ID, traceId);
        return result;
    }

    /** 消费前调用：从 message.headers 恢复 TraceId 到 ThreadContext */
    public static void restoreTraceId(YouYuMqMessage message) {
        String traceId = null;
        if (message.headers() != null) {
            traceId = message.headers().get(HEADER_TRACE_ID);
        }
        if (traceId == null || traceId.isBlank()) {
            traceId = TraceIdGenerator.generateRoot();
        }
        ThreadContext.put(TraceIdGenerator.TRACE_ID, traceId);
    }

    /** 消费结束后调用：清理 ThreadContext，避免线程复用污染 */
    public static void clearTraceId() {
        ThreadContext.remove(TraceIdGenerator.TRACE_ID);
    }

    /** 便捷方法：包装 Runnable 自动处理 TraceId 生命周期 */
    public static void wrap(Runnable consumer, YouYuMqMessage message) {
        restoreTraceId(message);
        try {
            consumer.run();
        } finally {
            clearTraceId();
        }
    }
}

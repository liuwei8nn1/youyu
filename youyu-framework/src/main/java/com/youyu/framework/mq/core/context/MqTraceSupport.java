package com.youyu.framework.mq.core.context;

import com.youyu.framework.context.web.util.TraceIdGenerator;
import com.youyu.framework.mq.core.YouYuMqMessage;
import org.apache.logging.log4j.ThreadContext;

import java.util.HashMap;
import java.util.Map;

/**
 * MQ TraceId 自动透传工具
 * <p>
 * 发送时：从 ThreadContext 取完整 TraceId，解析出 rootTraceId 注入 message.headers["__rootTraceId__"]
 * 消费时：从 message.headers 取 rootTraceId，生成新 spanId 拼接完整 TraceId 写回 ThreadContext
 * 结束后：清理 ThreadContext
 * <p>
 * 设计原则：
 * - MQ headers 中只存储 rootTraceId（不含 spanId），因为每个消费者是独立的"处理节点"，
 *   应有自己的 spanId，类似于 HTTP 请求到达新服务时 GlobalLogFilter 生成新 spanId 的逻辑
 * - 消费端读取 rootTraceId 后自行生成 spanId 并拼接完整 TraceId 写入 MDC
 */
public final class MqTraceSupport {

    public static final String HEADER_TRACE_ID = "__rootTraceId__";

    private MqTraceSupport() {}

    /**
     * 发送时调用：从当前线程获取 rootTraceId（不含 spanId），放入 headers
     * <p>
     * 只透传 rootTraceId，消费者会自行生成 spanId
     */
    public static Map<String, String> injectTraceId(Map<String, String> headers) {
        String rootTraceId = TraceIdGenerator.getCurrentRootTraceIdOrGenerate();
        Map<String, String> result = headers != null ? new HashMap<>(headers) : new HashMap<>();
        result.put(HEADER_TRACE_ID, rootTraceId);
        return result;
    }

    /**
     * 消费前调用：从 message.headers 读取 rootTraceId，生成新 spanId 后拼接完整 TraceId 写入 ThreadContext
     */
    public static void restoreTraceId(YouYuMqMessage message) {
        String rootTraceId = null;
        if (message != null && message.headers() != null) {
            rootTraceId = message.headers().get(HEADER_TRACE_ID);
        }
        if (rootTraceId == null || rootTraceId.isBlank()) {
            rootTraceId = TraceIdGenerator.generateRootTraceId();
        } else {
            rootTraceId = TraceIdGenerator.parseRootTraceId(rootTraceId);
        }
        String spanId = TraceIdGenerator.generateSpanId();
        String fullTraceId = TraceIdGenerator.composeFullTraceId(rootTraceId, spanId);
        ThreadContext.put(TraceIdGenerator.TRACE_ID, fullTraceId);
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
package com.youyu.ai.infrastructure.external.adapter.graph;

import com.youyu.ai.domain.model.ChatStreamEvent;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * 本次运行的 SSE 事件回调登记处。
 * <p>
 * 为什么不把回调塞进图的 state：state 会被 checkpoint 序列化落库，
 * {@code Consumer} 不可序列化，写进去要么报错要么把内存对象泄漏到存储里。
 * 所以 state 只放 {@code requestId} 这个字符串，回调按它在进程内取——同一个 JVM 内一定拿得到，
 * 跨实例也不需要（恢复执行时是新的请求，新的回调）。
 */
@Component
public class StreamSinkRegistry {

    private final Map<String, Consumer<ChatStreamEvent>> sinks = new ConcurrentHashMap<>();

    public void register(String requestId, Consumer<ChatStreamEvent> sink) {
        sinks.put(requestId, sink);
    }

    /**
     * 取回调。缺失说明调用链断了（图里没有带 requestId，或已清理），
     * 属于编码错误而不是运行期异常，直接抛。
     */
    public Consumer<ChatStreamEvent> require(String requestId) {
        Consumer<ChatStreamEvent> sink = sinks.get(requestId);
        if (sink == null) {
            throw new IllegalStateException("当前运行没有登记的流式回调: requestId=" + requestId);
        }
        return sink;
    }

    public void unregister(String requestId) {
        sinks.remove(requestId);
    }
}
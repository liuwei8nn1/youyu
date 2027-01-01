package com.youyu.ai.infrastructure.external.adapter.agent;

import com.alibaba.cloud.ai.graph.RunnableConfig;
import com.alibaba.cloud.ai.graph.checkpoint.BaseCheckpointSaver;
import com.alibaba.cloud.ai.graph.checkpoint.Checkpoint;
import org.springframework.ai.chat.messages.AssistantMessage;

import java.util.*;

/**
 * 检查点写入脱敏装饰器：在 {@link #put} 持久化边界清理待保存的状态副本，
 * 而不是修改正在执行的图状态。
 * <p>
 * 框架会在模型节点 / afterModel / 工具节点等多个时点写检查点，等到下一次模型调用前的 Hook
 * 再清理已经太晚（多检查点保留或中途退出会残留模型生成的非法工具入参）。
 * 这里只对白名单无参工具（当前仅 {@code getProductFacts}）的 {@code AssistantMessage.toolCalls.arguments}
 * 统一归一为 {@code {}}；原始状态仍保留原参数供 {@link ToolCallInterceptor} 判断是否合法并拒绝执行。
 */
public class SanitizingCheckpointSaver implements BaseCheckpointSaver {

    private static final String STATE_MESSAGES_KEY = "messages";

    private final BaseCheckpointSaver delegate;

    public SanitizingCheckpointSaver(BaseCheckpointSaver delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    /** 解开脱敏装饰器取底层存储，供按底层存储类型做能力判断（如仅允许 PostgresSaver 执行定向清理 SQL） */
    public static BaseCheckpointSaver unwrap(BaseCheckpointSaver saver) {
        BaseCheckpointSaver current = saver;
        while (current instanceof SanitizingCheckpointSaver wrapper) {
            current = wrapper.delegate;
        }
        return current;
    }

    @Override
    public Collection<Checkpoint> list(RunnableConfig config) {
        return delegate.list(config);
    }

    @Override
    public Optional<Checkpoint> get(RunnableConfig config) {
        return delegate.get(config);
    }

    @Override
    public RunnableConfig put(RunnableConfig config, Checkpoint checkpoint) throws Exception {
        return delegate.put(config, sanitizeCheckpoint(checkpoint));
    }

    @Override
    public Tag release(RunnableConfig config) throws Exception {
        return delegate.release(config);
    }

    /** 只清理待持久化的副本，不修改传入 checkpoint 的 state 与正在用的消息对象 */
    static Checkpoint sanitizeCheckpoint(Checkpoint checkpoint) {
        if (checkpoint == null || checkpoint.getState() == null || checkpoint.getState().isEmpty()) {
            return checkpoint;
        }
        Map<String, Object> state = checkpoint.getState();
        Object rawMessages = state.get(STATE_MESSAGES_KEY);
        if (!(rawMessages instanceof List<?> messages) || messages.isEmpty()) {
            return checkpoint;
        }
        boolean changed = false;
        List<Object> cleaned = new ArrayList<>(messages.size());
        for (Object item : messages) {
            if (item instanceof AssistantMessage assistant && assistant.hasToolCalls()) {
                List<AssistantMessage.ToolCall> calls = new ArrayList<>(assistant.getToolCalls().size());
                boolean messageChanged = false;
                for (AssistantMessage.ToolCall call : assistant.getToolCalls()) {
                    String cleanedArguments = ToolPayloadPolicy.modelArguments(call.name(), call.arguments());
                    if (!Objects.equals(cleanedArguments, call.arguments())) {
                        messageChanged = true;
                    }
                    calls.add(new AssistantMessage.ToolCall(call.id(), call.type(), call.name(), cleanedArguments));
                }
                if (messageChanged) {
                    cleaned.add(assistant.mutate().toolCalls(calls).build());
                    changed = true;
                    continue;
                }
            }
            cleaned.add(item);
        }
        if (!changed) {
            return checkpoint;
        }
        Map<String, Object> sanitizedState = new HashMap<>(state);
        sanitizedState.put(STATE_MESSAGES_KEY, cleaned);
        return Checkpoint.builder()
                .id(checkpoint.getId())
                .nodeId(checkpoint.getNodeId())
                .nextNodeId(checkpoint.getNextNodeId())
                .state(sanitizedState)
                .build();
    }
}

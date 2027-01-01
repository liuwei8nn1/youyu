package com.youyu.ai.infrastructure.external.adapter.agent;

import com.alibaba.cloud.ai.graph.RunnableConfig;
import com.alibaba.cloud.ai.graph.agent.hook.HookPosition;
import com.alibaba.cloud.ai.graph.agent.hook.HookPositions;
import com.alibaba.cloud.ai.graph.agent.hook.JumpTo;
import com.alibaba.cloud.ai.graph.agent.hook.messages.AgentCommand;
import com.alibaba.cloud.ai.graph.agent.hook.messages.MessagesModelHook;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 模型历史 / 检查点里的工具调用入参清理 Hook：
 * 白名单无参工具只接受空对象，模型一旦生成非法或非空参数（例如 bad-string / [] / 非空对象），
 * 即使拦截器在执行前已拒绝执行并返回固定错误，原始参数仍会留在 AssistantMessage.toolCalls 中，
 * 随下一次模型请求与检查点序列化继续传播。
 * <p>
 * 在每次模型调用前把这些无参工具调用在状态里的 arguments 归一为 {@code {}}，
 * 既保证模型请求干净，也让修复后的历史随检查点持久化。
 */
@HookPositions({HookPosition.BEFORE_MODEL})
class ToolCallHistorySanitizerHook extends MessagesModelHook {

    private static final String NAME = "ToolCallHistorySanitizer";

    @Override
    public String getName() {
        return NAME;
    }

    @Override
    public List<JumpTo> canJumpTo() {
        return List.of();
    }

    /** 先于摘要压缩执行：避免摘要模型看到未清理的非法工具入参 */
    @Override
    public int getOrder() {
        return -100;
    }

    @Override
    public AgentCommand beforeModel(List<Message> previousMessages, RunnableConfig config) {
        if (previousMessages == null || previousMessages.isEmpty()) {
            return new AgentCommand(List.of());
        }
        boolean changed = false;
        List<Message> sanitized = new ArrayList<>(previousMessages.size());
        for (Message message : previousMessages) {
            if (message instanceof AssistantMessage assistant && assistant.hasToolCalls()) {
                List<AssistantMessage.ToolCall> calls = new ArrayList<>(assistant.getToolCalls().size());
                boolean messageChanged = false;
                for (AssistantMessage.ToolCall call : assistant.getToolCalls()) {
                    String cleaned = ToolPayloadPolicy.modelArguments(call.name(), call.arguments());
                    if (!Objects.equals(cleaned, call.arguments())) {
                        messageChanged = true;
                    }
                    calls.add(new AssistantMessage.ToolCall(call.id(), call.type(), call.name(), cleaned));
                }
                if (messageChanged) {
                    sanitized.add(assistant.mutate().toolCalls(calls).build());
                    changed = true;
                    continue;
                }
            }
            sanitized.add(message);
        }
        return new AgentCommand(changed ? sanitized : previousMessages);
    }
}

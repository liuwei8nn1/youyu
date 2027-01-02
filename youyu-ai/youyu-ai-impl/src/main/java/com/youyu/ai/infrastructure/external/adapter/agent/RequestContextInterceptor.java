package com.youyu.ai.infrastructure.external.adapter.agent;

import com.alibaba.cloud.ai.graph.agent.interceptor.ModelCallHandler;
import com.alibaba.cloud.ai.graph.agent.interceptor.ModelInterceptor;
import com.alibaba.cloud.ai.graph.agent.interceptor.ModelRequest;
import com.alibaba.cloud.ai.graph.agent.interceptor.ModelResponse;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * 把本轮请求态的上下文（system prompt、productId）与模型参数注入本次模型请求。
 * <p>
 * 不放进 Agent 构建期字段：Agent 实例按「提供商配置版本 + 实际参数」跨请求复用，
 * 系统提示与商品锚点按轮传入（RunnableConfig.metadata 会被 AgentLlmNode 合进
 * ModelRequest.context），同一会话内切换商品不会污染状态或其他会话。
 * <p>
 * 同时把状态里的摘要 SystemMessage（{@link ConversationSummaryHook} 写入，位于首条提问之后）
 * 折叠进最前面的系统提示并从消息列表移除：既保证摘要不会因窗口裁剪丢失，也避免部分
 * OpenAI 兼容厂商不接受「system 出现在消息中段」。
 */
class RequestContextInterceptor extends ModelInterceptor {

    /** RunnableConfig metadata 键：本轮系统提示 */
    static final String CONTEXT_SYSTEM_PROMPT = "ai.chat.systemPrompt";

    /** RunnableConfig metadata 键：本轮商品 ID（可为空；后续商品工具/商品说明从这里取） */
    static final String CONTEXT_PRODUCT_ID = "ai.chat.productId";

    /** RunnableConfig metadata 键：本轮模型调用预算（调用序号计数，最后一次调用不再提供工具定义） */
    static final String CONTEXT_MODEL_CALL_BUDGET = "ai.chat.modelCallBudget";

    private final ToolCallingChatOptions options;
    private final int maxCallsPerTool;
    private final int maxTotalToolCalls;

    /** 单轮提问内的模型调用预算：每次模型请求递增计数，最后一次允许的调用不再暴露工具 */
    static final class ModelCallBudget {

        private final int maxCalls;
        private int used;

        ModelCallBudget(int maxCalls) {
            this.maxCalls = Math.max(1, maxCalls);
        }

        /** 标记即将发起一次模型调用，返回该次调用是否仍允许提供工具定义（最后一次允许调用返回 false） */
        synchronized boolean allowToolsForNextCall() {
            int callIndex = ++used;
            return callIndex < maxCalls;
        }
    }

    RequestContextInterceptor(ToolCallingChatOptions options, int maxCallsPerTool, int maxTotalToolCalls) {
        this.options = options;
        this.maxCallsPerTool = maxCallsPerTool;
        this.maxTotalToolCalls = maxTotalToolCalls;
    }

    @Override
    public String getName() {
        return "RequestContext";
    }

    @Override
    public ModelResponse interceptModel(ModelRequest request, ModelCallHandler handler) {
        String systemPrompt = textOf(request.getContext().get(CONTEXT_SYSTEM_PROMPT));
        boolean allowTools = true;
        Object budget = request.getContext().get(CONTEXT_MODEL_CALL_BUDGET);
        if (budget instanceof ModelCallBudget modelCallBudget) {
            allowTools = modelCallBudget.allowToolsForNextCall();
        }
        ModelRequest.Builder builder = ModelRequest.builder(request).options(optionsOf(request, allowTools));

        // 已完成轮次的商品工具调用 / 响应不进入本次模型请求（商品上下文只对当前消息生效）
        List<Message> messages = ConversationToolHistoryFilter.stripCompletedProductTools(request.getMessages());
        List<Message> filtered = new ArrayList<>();
        StringBuilder summary = new StringBuilder();
        boolean hasSummary = false;
        if (messages != null) {
            for (Message message : messages) {
                if (ConversationSummaryHook.isSummaryMessage(message)) {
                    if (summary.length() > 0) {
                        summary.append("\n\n");
                    }
                    summary.append(message.getText());
                    hasSummary = true;
                } else {
                    filtered.add(message);
                }
            }
        }
        if (messages != null) {
            builder.messages(filtered);
        }

        StringBuilder finalSystem = new StringBuilder();
        if (StringUtils.hasText(systemPrompt)) {
            finalSystem.append(systemPrompt);
        }
        if (summary.length() > 0) {
            if (finalSystem.length() > 0) {
                finalSystem.append("\n\n");
            }
            finalSystem.append(summary);
        }
        if (finalSystem.length() > 0) {
            builder.systemMessage(new SystemMessage(finalSystem.toString()));
        }
        return handler.call(builder.build());
    }

    private static String textOf(Object value) {
        return value == null ? null : value.toString();
    }

    /**
     * 本轮生效的模型选项：以 Agent 已装配的请求选项（含工具调用定义）为基底做 mutate，
     * 只覆盖本服务固定的模型名 / 温度 / maxTokens。不能直接替换成构造期固定的 options，
     * 否则 AgentLlmNode 合并进请求选项的 toolCallbacks 会被丢掉，工具永远不会被模型看到。
     */
    private ToolCallingChatOptions optionsOf(ModelRequest request, boolean allowTools) {
        ToolCallingChatOptions requestOptions = request.getOptions();
        ToolCallingChatOptions.Builder<?> builder = requestOptions != null ? requestOptions.mutate() : options.mutate();
        builder.model(options.getModel());
        if (options.getTemperature() != null) {
            builder.temperature(options.getTemperature());
        }
        if (options.getMaxTokens() != null) {
            builder.maxTokens(options.getMaxTokens());
        }
        if (!allowTools) {
            // 已达最后一次允许的模型调用（或本轮不提供工具）：清空工具定义，让模型基于已有信息直接生成回答
            builder.toolCallbacks(List.of());
            return builder.build();
        }
        // SAA 的 ModelRequest.options 默认不带工具定义（工具放在 AgentLlmNode 节点侧），
        // 这里把本 Agent 装配的工具定义补进模型请求，否则下游 filterToolCallbacks 会拿到空列表、工具不可用
        List<ToolCallback> merged = mergeToolCallbacks(requestOptions == null ? null : requestOptions.getToolCallbacks(),
                options.getToolCallbacks());
        if (!merged.isEmpty()) {
            builder.toolCallbacks(filterToolCallbacks(merged, hasProductContext(request), request.getMessages()));
        }
        return builder.build();
    }

    /** 商品工具只在本轮带商品上下文且未耗尽工具调用预算时提供，避免无商品轮次或额度耗尽后的无效工具调用 */
    private List<ToolCallback> filterToolCallbacks(List<ToolCallback> callbacks, boolean hasProductContext,
                                                   List<Message> messages) {
        List<ToolCallback> result = new ArrayList<>(callbacks.size());
        for (ToolCallback callback : callbacks) {
            String toolName = callback.getToolDefinition() == null ? null : callback.getToolDefinition().name();
            if (ProductFactsTool.TOOL_NAME.equals(toolName)
                    && (!hasProductContext || productToolBudgetExhausted(messages))) {
                continue;
            }
            result.add(callback);
        }
        return result;
    }

    /**
     * 与 SAA AgentToolNode.checkToolCallLimits 同口径：从当前轮最后一个 UserMessage 之后统计
     * ToolResponseMessage（含未注册工具或超限额被框架直接拒绝产生的工具响应），-1 表示不限次数。
     */
    private boolean productToolBudgetExhausted(List<Message> messages) {
        if (maxCallsPerTool < 0 && maxTotalToolCalls < 0) {
            return false;
        }
        int total = 0;
        int productCount = 0;
        if (messages != null) {
            for (int i = messages.size() - 1; i >= 0; i--) {
                Message message = messages.get(i);
                if (message instanceof UserMessage) {
                    break;
                }
                if (message instanceof ToolResponseMessage toolResponse) {
                    for (ToolResponseMessage.ToolResponse response : toolResponse.getResponses()) {
                        total++;
                        if (ProductFactsTool.TOOL_NAME.equals(response.name())) {
                            productCount++;
                        }
                    }
                }
            }
        }
        return (maxTotalToolCalls >= 0 && total >= maxTotalToolCalls)
                || (maxCallsPerTool >= 0 && productCount >= maxCallsPerTool);
    }

    private static boolean hasProductContext(ModelRequest request) {
        Object productId = request.getContext().get(CONTEXT_PRODUCT_ID);
        return productId != null && StringUtils.hasText(productId.toString());
    }

    private static List<ToolCallback> mergeToolCallbacks(List<ToolCallback> requestCallbacks,
                                                         List<ToolCallback> agentCallbacks) {
        LinkedHashMap<String, ToolCallback> merged = new LinkedHashMap<>();
        addCallbacks(merged, requestCallbacks);
        addCallbacks(merged, agentCallbacks);
        return new ArrayList<>(merged.values());
    }

    private static void addCallbacks(LinkedHashMap<String, ToolCallback> merged, List<ToolCallback> callbacks) {
        if (callbacks == null) {
            return;
        }
        for (ToolCallback callback : callbacks) {
            if (callback != null && callback.getToolDefinition() != null
                    && callback.getToolDefinition().name() != null) {
                merged.putIfAbsent(callback.getToolDefinition().name(), callback);
            }
        }
    }
}
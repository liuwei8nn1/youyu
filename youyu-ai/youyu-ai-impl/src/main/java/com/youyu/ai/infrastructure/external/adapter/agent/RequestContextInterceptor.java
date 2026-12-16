package com.youyu.ai.infrastructure.external.adapter.agent;

import com.alibaba.cloud.ai.graph.agent.interceptor.ModelCallHandler;
import com.alibaba.cloud.ai.graph.agent.interceptor.ModelInterceptor;
import com.alibaba.cloud.ai.graph.agent.interceptor.ModelRequest;
import com.alibaba.cloud.ai.graph.agent.interceptor.ModelResponse;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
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

    private final ToolCallingChatOptions options;

    RequestContextInterceptor(ToolCallingChatOptions options) {
        this.options = options;
    }

    @Override
    public String getName() {
        return "RequestContext";
    }

    @Override
    public ModelResponse interceptModel(ModelRequest request, ModelCallHandler handler) {
        String systemPrompt = textOf(request.getContext().get(CONTEXT_SYSTEM_PROMPT));
        ModelRequest.Builder builder = ModelRequest.builder(request).options(options);

        List<Message> messages = request.getMessages();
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
        if (hasSummary) {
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
}
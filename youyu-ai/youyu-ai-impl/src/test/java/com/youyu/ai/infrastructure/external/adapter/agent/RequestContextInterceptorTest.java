package com.youyu.ai.infrastructure.external.adapter.agent;

import com.alibaba.cloud.ai.graph.agent.interceptor.ModelRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RequestContextInterceptorTest {

    @Test
    @DisplayName("保留 Agent 装配进请求选项的工具定义与工具上下文，只覆盖本服务固定的模型参数")
    void preservesRequestToolCallbacksAndOverridesModelOptions() {
        ToolCallback toolCallback = mock(ToolCallback.class);
        ToolCallingChatOptions fixed = ToolCallingChatOptions.builder()
                .model("fixed-model").temperature(0.3).maxTokens(256).build();
        ToolCallingChatOptions agentOptions = ToolCallingChatOptions.builder()
                .model("agent-model").temperature(0.9).maxTokens(999)
                .toolCallbacks(List.of(toolCallback)).toolContext("k", "v").build();
        ModelRequest request = ModelRequest.builder()
                .messages(List.of(new UserMessage("这个商品怎么样")))
                .options(agentOptions)
                .context(Map.of(RequestContextInterceptor.CONTEXT_SYSTEM_PROMPT, "系统提示"))
                .build();

        RequestContextInterceptor interceptor = new RequestContextInterceptor(fixed, 2, 4);
        AtomicReference<ModelRequest> captured = new AtomicReference<>();
        interceptor.interceptModel(request, req -> {
            captured.set(req);
            return null;
        });

        ToolCallingChatOptions options = captured.get().getOptions();
        assertEquals("fixed-model", options.getModel());
        assertEquals(0.3, options.getTemperature());
        assertEquals(256, options.getMaxTokens());
        assertEquals(1, options.getToolCallbacks().size(), "工具定义不能被拦截器覆盖丢掉");
        assertEquals(toolCallback, options.getToolCallbacks().get(0));
        assertEquals("v", options.getToolContext().get("k"));
    }

    @Test
    @DisplayName("模型调用预算：最后一次允许的调用清空工具定义，之前调用保留工具；上限 1 时首次即不提供工具")
    void modelCallBudgetStripsToolsOnLastAllowedCall() {
        ToolCallback toolCallback = mock(ToolCallback.class);
        RequestContextInterceptor interceptor = new RequestContextInterceptor(ToolCallingChatOptions.builder()
                .model("fixed-model").build(), 2, 4);
        RequestContextInterceptor.ModelCallBudget twoCalls = new RequestContextInterceptor.ModelCallBudget(2);
        ToolCallingChatOptions requestOptions = ToolCallingChatOptions.builder()
                .model("agent-model").toolCallbacks(List.of(toolCallback)).build();

        List<ModelRequest> captured = new java.util.ArrayList<>();
        for (int i = 0; i < 2; i++) {
            ModelRequest request = ModelRequest.builder()
                    .messages(List.of(new UserMessage("这个商品怎么样")))
                    .options(requestOptions)
                    .context(Map.of(
                            RequestContextInterceptor.CONTEXT_SYSTEM_PROMPT, "系统提示",
                            RequestContextInterceptor.CONTEXT_MODEL_CALL_BUDGET, twoCalls))
                    .build();
            interceptor.interceptModel(request, req -> {
                captured.add(req);
                return null;
            });
        }
        assertEquals(1, captured.get(0).getOptions().getToolCallbacks().size(), "第一次调用应保留工具定义");
        assertEquals(0, captured.get(1).getOptions().getToolCallbacks().size(), "最后一次允许调用应清空工具定义");

        RequestContextInterceptor.ModelCallBudget oneCall = new RequestContextInterceptor.ModelCallBudget(1);
        AtomicReference<ModelRequest> firstOnly = new AtomicReference<>();
        ModelRequest request = ModelRequest.builder()
                .messages(List.of(new UserMessage("你好")))
                .options(requestOptions)
                .context(Map.of(RequestContextInterceptor.CONTEXT_MODEL_CALL_BUDGET, oneCall))
                .build();
        interceptor.interceptModel(request, req -> {
            firstOnly.set(req);
            return null;
        });
        assertEquals(0, firstOnly.get().getOptions().getToolCallbacks().size(), "上限 1 时首次调用即不提供工具");
    }

    @Test
    @DisplayName("商品工具：无商品上下文不提供；当前轮 ToolResponse 达到预算后移除，-1 表示不限次数")
    void hidesProductToolWithoutContextOrWhenBudgetExhausted() {
        ToolCallback productTool = productCallback();
        ToolCallingChatOptions requestOptions = ToolCallingChatOptions.builder()
                .model("agent-model").toolCallbacks(List.of(productTool)).build();

        ToolCallingChatOptions noContext = optionsAfter(new RequestContextInterceptor(
                ToolCallingChatOptions.builder().model("fixed-model").build(), 2, 4), requestOptions,
                List.of(new UserMessage("这个商品怎么样")), contextWithoutProduct());
        assertEquals(0, noContext.getToolCallbacks().size(), "没有 productId 的轮次不应提供商品工具");

        RequestContextInterceptor interceptor = new RequestContextInterceptor(
                ToolCallingChatOptions.builder().model("fixed-model").build(), 1, 4);
        List<Message> oneProductResponse = List.of(
                new UserMessage("这个商品怎么样"),
                AssistantMessage.builder().toolCalls(List.of(
                        new AssistantMessage.ToolCall("c1", "function", ProductFactsTool.TOOL_NAME, "{}"))).build(),
                toolResponses("r1", ProductFactsTool.TOOL_NAME));
        assertEquals(1, optionsAfter(interceptor, requestOptions,
                List.of(new UserMessage("这个商品怎么样")), contextWithProduct()).getToolCallbacks().size());
        assertEquals(0, optionsAfter(interceptor, requestOptions, oneProductResponse, contextWithProduct())
                .getToolCallbacks().size(), "单工具额度耗尽后应立即移除商品工具");

        // -1 不限单工具次数：单工具响应已达 2 次仍提供；但总次数 -1 时也不受总次数限制
        RequestContextInterceptor unlimitedPerTool = new RequestContextInterceptor(
                ToolCallingChatOptions.builder().model("fixed-model").build(), -1, 4);
        List<Message> twoProductResponses = List.of(
                new UserMessage("这个商品怎么样"),
                toolResponses("r1", ProductFactsTool.TOOL_NAME),
                toolResponses("r2", ProductFactsTool.TOOL_NAME));
        assertEquals(1, optionsAfter(unlimitedPerTool, requestOptions, twoProductResponses, contextWithProduct())
                .getToolCallbacks().size(), "-1 表示单工具不限次数，不应被转成 0");
        RequestContextInterceptor unlimitedTotal = new RequestContextInterceptor(
                ToolCallingChatOptions.builder().model("fixed-model").build(), 2, -1);
        List<Message> manyOtherToolResponses = List.of(
                new UserMessage("这个商品怎么样"),
                toolResponses("u1", "otherTool"), toolResponses("u2", "otherTool"),
                toolResponses("u3", "otherTool"), toolResponses("u4", "otherTool"));
        assertEquals(1, optionsAfter(unlimitedTotal, requestOptions, manyOtherToolResponses, contextWithProduct())
                .getToolCallbacks().size(), "-1 表示总次数不限，其他工具响应再多也不影响商品工具");

        // 未注册工具产生的 ToolResponse 也计入总次数：3 个未注册工具响应 + 1 个商品工具响应后总次数达 4，移除工具
        RequestContextInterceptor totalFour = new RequestContextInterceptor(
                ToolCallingChatOptions.builder().model("fixed-model").build(), 2, 4);
        List<Message> mixedResponses = List.of(
                new UserMessage("这个商品怎么样"),
                toolResponses("u1", "unknownTool"), toolResponses("u2", "unknownTool"),
                toolResponses("u3", "unknownTool"), toolResponses("p1", ProductFactsTool.TOOL_NAME));
        assertEquals(0, optionsAfter(totalFour, requestOptions, mixedResponses, contextWithProduct())
                .getToolCallbacks().size(), "总次数预算应包含当前轮所有工具响应");
    }

    private static ToolResponseMessage toolResponses(String id, String toolName) {
        return ToolResponseMessage.builder()
                .responses(List.of(new ToolResponseMessage.ToolResponse(id, toolName, "ok")))
                .build();
    }

    private static Map<String, Object> contextWithoutProduct() {
        return Map.of(RequestContextInterceptor.CONTEXT_SYSTEM_PROMPT, "系统提示");
    }

    private static Map<String, Object> contextWithProduct() {
        return Map.of(RequestContextInterceptor.CONTEXT_SYSTEM_PROMPT, "系统提示",
                RequestContextInterceptor.CONTEXT_PRODUCT_ID, "888");
    }

    private static ToolCallingChatOptions optionsAfter(RequestContextInterceptor interceptor,
                                                       ToolCallingChatOptions requestOptions, List<Message> messages,
                                                       Map<String, Object> context) {
        AtomicReference<ModelRequest> captured = new AtomicReference<>();
        ModelRequest request = ModelRequest.builder()
                .messages(messages)
                .options(requestOptions)
                .context(context)
                .build();
        interceptor.interceptModel(request, req -> {
            captured.set(req);
            return null;
        });
        return captured.get().getOptions();
    }

    private static ToolCallback productCallback() {
        ToolCallback callback = mock(ToolCallback.class);
        ToolDefinition definition = mock(ToolDefinition.class);
        when(callback.getToolDefinition()).thenReturn(definition);
        when(definition.name()).thenReturn(ProductFactsTool.TOOL_NAME);
        return callback;
    }
}

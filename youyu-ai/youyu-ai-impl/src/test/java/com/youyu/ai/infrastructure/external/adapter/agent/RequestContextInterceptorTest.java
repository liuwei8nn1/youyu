package com.youyu.ai.infrastructure.external.adapter.agent;

import com.alibaba.cloud.ai.graph.agent.interceptor.ModelRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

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

        RequestContextInterceptor interceptor = new RequestContextInterceptor(fixed);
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
                .model("fixed-model").build());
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
}

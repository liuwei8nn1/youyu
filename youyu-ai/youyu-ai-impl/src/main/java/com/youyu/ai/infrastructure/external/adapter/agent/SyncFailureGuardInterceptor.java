package com.youyu.ai.infrastructure.external.adapter.agent;

import com.alibaba.cloud.ai.graph.agent.interceptor.ModelCallHandler;
import com.alibaba.cloud.ai.graph.agent.interceptor.ModelInterceptor;
import com.alibaba.cloud.ai.graph.agent.interceptor.ModelRequest;
import com.alibaba.cloud.ai.graph.agent.interceptor.ModelResponse;
import org.springframework.ai.chat.messages.AssistantMessage;

/**
 * 同步异常兜底：AgentLlmNode 在流式分支会把「创建流阶段」的异常 catch 成一条
 * {@code "Exception: " + message} 的普通 AssistantMessage（框架自带的重试/降级拦截器靠这个前缀识别）。
 * <p>
 * 这里识别这种响应并转抛，避免被当成正常回答写入检查点、按 SUCCESS 记账。
 * 订阅后发生的错误走 Flux onError，不经过这里。
 */
class SyncFailureGuardInterceptor extends ModelInterceptor {

    private static final String EXCEPTION_PREFIX = "Exception: ";

    @Override
    public String getName() {
        return "SyncFailureGuard";
    }

    @Override
    public ModelResponse interceptModel(ModelRequest request, ModelCallHandler handler) {
        ModelResponse response = handler.call(request);
        if (response.getMessage() instanceof AssistantMessage message) {
            String text = message.getText();
            if (text != null && text.startsWith(EXCEPTION_PREFIX)) {
                throw new IllegalStateException(text.substring(EXCEPTION_PREFIX.length()));
            }
        }
        return response;
    }
}
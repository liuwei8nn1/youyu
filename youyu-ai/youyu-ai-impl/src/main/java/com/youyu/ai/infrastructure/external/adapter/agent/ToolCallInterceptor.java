package com.youyu.ai.infrastructure.external.adapter.agent;

import com.alibaba.cloud.ai.graph.agent.interceptor.ToolCallHandler;
import com.alibaba.cloud.ai.graph.agent.interceptor.ToolCallRequest;
import com.alibaba.cloud.ai.graph.agent.interceptor.ToolCallResponse;
import com.alibaba.cloud.ai.graph.agent.interceptor.ToolInterceptor;
import com.youyu.ai.domain.model.AiStreamCancelledException;
import com.youyu.ai.domain.model.AiToolCall;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Map;

/**
 * 工具调用采集拦截器：进入时按发起顺序分配 callIndex，结束后把明细写内存采集器并发 SSE 事件。
 */
@Slf4j
@Component
public class ToolCallInterceptor extends ToolInterceptor {

    @Resource
    private AiTurnRecorderRegistry recorderRegistry;

    @Override
    public String getName() {
        return "ToolCallInterceptor";
    }

    @Override
    public ToolCallResponse interceptToolCall(ToolCallRequest request, ToolCallHandler handler) {
        AiTurnRecorder recorder = recorder(request);
        if (recorder == null) {
            return handler.call(request);
        }
        AiTurnRecorder.ToolCallStart start = recorder.beginToolCall(request.getToolCallId(),
                request.getToolName(), request.getArguments());
        try {
            // TODO 阶段 C 接入业务工具前：arguments/result 按方案 §3.3.3 做脱敏白名单后再落库与推送 SSE
            ToolCallResponse response = handler.call(request);
            if (response == null) {
                recorder.finishToolCall(start, null, AiToolCall.STATUS_FAIL, "EMPTY_TOOL_RESPONSE");
                return null;
            }
            if (response.isError()) {
                int status = isTimeout(response.getResult()) ? AiToolCall.STATUS_TIMEOUT : AiToolCall.STATUS_FAIL;
                String errorCode = status == AiToolCall.STATUS_TIMEOUT ? "TOOL_TIMEOUT" : "TOOL_ERROR";
                recorder.finishToolCall(start, response.getResult(), status, errorCode);
            } else {
                recorder.finishToolCall(start, response.getResult(), AiToolCall.STATUS_SUCCESS, null);
            }
            return response;
        } catch (AiStreamCancelledException e) {
            // 客户端取消不是工具执行失败，直接透传，避免重复收尾/误记失败
            throw e;
        } catch (RuntimeException e) {
            int status = isTimeout(e.getMessage()) ? AiToolCall.STATUS_TIMEOUT : AiToolCall.STATUS_FAIL;
            String errorCode = status == AiToolCall.STATUS_TIMEOUT ? "TOOL_TIMEOUT" : e.getClass().getSimpleName();
            recorder.finishToolCall(start, e.getMessage(), status, errorCode);
            throw e;
        }
    }

    private AiTurnRecorder recorder(ToolCallRequest request) {
        if (request == null || request.getContext() == null) {
            return null;
        }
        Map<String, Object> context = request.getContext();
        Long turnId = parseLong(context.get(AiRunMetadata.TURN_ID));
        return recorderRegistry.find(turnId);
    }

    private static boolean isTimeout(String message) {
        if (message == null) {
            return false;
        }
        String lower = message.toLowerCase(Locale.ROOT);
        return lower.contains("timeout") || lower.contains("timed out") || lower.contains("超时");
    }

    private static Long parseLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
package com.youyu.ai.infrastructure.external.adapter.agent;

import com.alibaba.cloud.ai.graph.agent.interceptor.ModelRequest;
import com.alibaba.cloud.ai.graph.agent.interceptor.StreamingModelInterceptor;
import com.youyu.ai.domain.model.ChatStreamEvent;
import com.youyu.common.exception.YouyuException;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 流式模型调用采集拦截器：只写内存 {@link AiTurnRecorder}，不直接写数据库。
 * <p>
 * usage 与 reasoning 增量只存在于流式 chunk 中（{@code afterStreamComplete} 的 AssistantMessage 是
 * 框架用累计文本重建的，不含 usage/reasoning），所以必须在 {@code onStreamChunk} 采集；
 * {@code afterStreamComplete} 仅负责收尾该次调用。
 */
@Slf4j
@Component
public class ModelCallStreamingInterceptor implements StreamingModelInterceptor {

    @Resource
    private AiTurnRecorderRegistry recorderRegistry;

    @Override
    public ModelRequest beforeStreamCall(ModelRequest request) {
        if (request == null || request.getContext() == null) {
            return request;
        }
        Map<String, Object> context = request.getContext();
        Long turnId = parseLong(context.get(AiRunMetadata.TURN_ID));
        AiTurnRecorder recorder = recorderRegistry.find(turnId);
        if (recorder == null) {
            return request;
        }
        AiTurnRecorder.ModelCallState state = recorder.beginModelCall(
                stringValue(context.get(AiRunMetadata.PROVIDER_CODE)),
                stringValue(context.get(AiRunMetadata.MODEL)),
                parsePrice(context.get(AiRunMetadata.INPUT_PRICE_PER_1K)),
                parsePrice(context.get(AiRunMetadata.OUTPUT_PRICE_PER_1K)));
        context.put(AiRunMetadata.MODEL_CALL_STATE, state);
        return request;
    }

    @Override
    public ChatResponse onStreamChunk(ChatResponse chatResponse, ModelRequest request) {
        if (chatResponse == null || request == null) {
            return chatResponse;
        }
        AiTurnRecorder recorder = recorder(request);
        AiTurnRecorder.ModelCallState state = state(request);
        if (recorder == null || state == null) {
            return chatResponse;
        }
        Usage usage = chatResponse.getMetadata() == null ? null : chatResponse.getMetadata().getUsage();
        if (usage != null) {
            recorder.acceptUsage(state, usage.getPromptTokens(), usage.getCompletionTokens());
        }
        String reasoning = ReasoningContentExtractor.extract(chatResponse, reasoningKey(request));
        if (!reasoning.isEmpty()) {
            recorder.appendReasoning(state, reasoning, reasoningMode(request));
        }
        return chatResponse;
    }

    @Override
    public void afterStreamComplete(AssistantMessage message, ModelRequest request) {
        AiTurnRecorder recorder = recorder(request);
        AiTurnRecorder.ModelCallState state = state(request);
        if (recorder != null && state != null) {
            recorder.finishModelCall(state, true, null);
        }
    }

    @Override
    public void onStreamError(Throwable throwable, ModelRequest request) {
        AiTurnRecorder recorder = recorder(request);
        AiTurnRecorder.ModelCallState state = state(request);
        if (recorder != null && state != null) {
            recorder.finishModelCall(state, false, errorCodeOf(throwable));
        }
    }

    private AiTurnRecorder recorder(ModelRequest request) {
        if (request == null || request.getContext() == null) {
            return null;
        }
        return recorderRegistry.find(parseLong(request.getContext().get(AiRunMetadata.TURN_ID)));
    }

    /** 厂商声明或默认的思考字段 key；为空时由提取器走通用兜底扫描 */
    private String reasoningKey(ModelRequest request) {
        if (request == null || request.getContext() == null) {
            return null;
        }
        return stringValue(request.getContext().get(AiRunMetadata.REASONING_KEY));
    }

    /** 厂商声明的思考口径：CUMULATIVE / DELTA；为空时采集器走前缀启发式 */
    private String reasoningMode(ModelRequest request) {
        if (request == null || request.getContext() == null) {
            return null;
        }
        return stringValue(request.getContext().get(AiRunMetadata.REASONING_MODE));
    }

    private AiTurnRecorder.ModelCallState state(ModelRequest request) {
        if (request == null || request.getContext() == null) {
            return null;
        }
        Object state = request.getContext().get(AiRunMetadata.MODEL_CALL_STATE);
        return state instanceof AiTurnRecorder.ModelCallState modelCallState ? modelCallState : null;
    }

    private static String errorCodeOf(Throwable throwable) {
        if (throwable == null) {
            return "STREAM_ERROR";
        }
        if (throwable instanceof YouyuException youyuException) {
            return youyuException.code();
        }
        return throwable.getClass().getSimpleName();
    }

    private static String stringValue(Object value) {
        return value == null ? null : String.valueOf(value);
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

    private static int parsePrice(Object value) {
        if (value == null) {
            return 0;
        }
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
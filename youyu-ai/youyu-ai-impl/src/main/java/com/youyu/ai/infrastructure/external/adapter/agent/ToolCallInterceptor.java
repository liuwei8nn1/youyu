package com.youyu.ai.infrastructure.external.adapter.agent;

import com.alibaba.cloud.ai.graph.agent.interceptor.ToolCallHandler;
import com.alibaba.cloud.ai.graph.agent.interceptor.ToolCallRequest;
import com.alibaba.cloud.ai.graph.agent.interceptor.ToolCallResponse;
import com.alibaba.cloud.ai.graph.agent.interceptor.ToolInterceptor;
import com.youyu.ai.domain.model.AiStreamCancelledException;
import com.youyu.ai.domain.model.AiToolCall;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.execution.ToolExecutionExceptionProcessor;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Map;

/**
 * 工具调用采集拦截器：进入时按发起顺序分配 callIndex，结束后把明细写内存采集器并发 SSE 事件。
 * <p>
 * 落库与 SSE 前统一经过 {@link ToolPayloadPolicy} 白名单脱敏：正常结果只有登记过的工具允许保留正文，
 * 未登记工具的结果、以及任何工具的异常 / 超时错误详情一律替换为脱敏占位，避免内部字段、
 * 用户输入、依赖地址或异常栈进入账本与前端。
 * <p>
 * 执行前还会按策略校验 / 归一入参（白名单无参工具只接受空参数，非法参数直接返回固定失败结果不执行）；
 * 框架层通过 {@link ToolExecutionExceptionProcessor} 把工具异常转换成普通响应时，由同线程提示码识别为失败，
 * 并把返回给模型 / 检查点的错误响应同步替换为固定占位。
 */
@Slf4j
@Component
public class ToolCallInterceptor extends ToolInterceptor {

    private static final String ERROR_CODE_TIMEOUT = "TOOL_TIMEOUT";

    private static final String ERROR_CODE_ERROR = "TOOL_ERROR";

    private static final String ERROR_CODE_INVALID_ARGUMENTS = "TOOL_INVALID_ARGS";

    /**
     * 给 SAA 用的工具异常处理器：不返回异常详情，只返回固定脱敏占位，并通过同线程提示码让外层拦截器记为失败。
     */
    static final ToolExecutionExceptionProcessor SAFE_EXCEPTION_PROCESSOR = error -> {
        boolean timeout = isTimeout(error.getMessage()) || hasTimeoutCause(error);
        ProductFactsTool.markFailure(timeout ? ProductFactsTool.FAILURE_TIMEOUT : ProductFactsTool.FAILURE_ERROR);
        return ToolPayloadPolicy.failureResult(timeout);
    };

    @Resource
    private AiTurnRecorderRegistry recorderRegistry;

    @Override
    public String getName() {
        return "ToolCallInterceptor";
    }

    @Override
    public ToolCallResponse interceptToolCall(ToolCallRequest request, ToolCallHandler handler) {
        // 清掉同线程可能残留的工具状态提示（工具内部降级 / 框架异常处理器写入）
        ProductFactsTool.clearFailureHint();
        AiTurnRecorder recorder = recorder(request);
        ToolPayloadPolicy.ArgumentCheck check =
                ToolPayloadPolicy.checkArguments(request.getToolName(), request.getArguments());
        if (recorder == null) {
            return interceptWithoutRecorder(request, handler, check);
        }
        AiTurnRecorder.ToolCallStart start = recorder.beginToolCall(request.getToolCallId(),
                request.getToolName(), check.recorded());
        if (!check.valid()) {
            // 白名单无参工具收到非法入参：不进入框架执行，避免参数绑定异常原文泄漏
            recorder.finishToolCall(start, ToolPayloadPolicy.invalidArgumentsResult(), AiToolCall.STATUS_FAIL,
                    ERROR_CODE_INVALID_ARGUMENTS);
            return invalidArgumentsResponse(request);
        }
        ToolCallRequest effectiveRequest = effectiveRequest(request, check);
        try {
            ToolCallResponse response = handler.call(effectiveRequest);
            // 工具内部已降级（不抛异常但确实失败 / 超时）或框架异常处理器介入时，用提示码修正状态
            String failureHint = ProductFactsTool.consumeFailureHint();
            if (response == null) {
                recorder.finishToolCall(start, null, AiToolCall.STATUS_FAIL, "EMPTY_TOOL_RESPONSE");
                return null;
            }
            if (response.isError()) {
                // 框架错误响应：详情不落库 / 不下发 / 不回灌模型，只看原始文本判定是否超时
                boolean timeout = isTimeout(response.getResult());
                recorder.finishToolCall(start, ToolPayloadPolicy.failureResult(timeout),
                        timeout ? AiToolCall.STATUS_TIMEOUT : AiToolCall.STATUS_FAIL,
                        timeout ? ERROR_CODE_TIMEOUT : ERROR_CODE_ERROR);
                return errorResponse(request, timeout);
            }
            if (failureHint != null) {
                boolean timeout = ERROR_CODE_TIMEOUT.equals(failureHint);
                String storedResult = ToolPayloadPolicy.result(request.getToolName(), response.getResult());
                recorder.finishToolCall(start, storedResult,
                        timeout ? AiToolCall.STATUS_TIMEOUT : AiToolCall.STATUS_FAIL,
                        timeout ? ERROR_CODE_TIMEOUT : ERROR_CODE_ERROR);
                // 返回给模型 / 检查点的内容同样只保留脱敏后文本（框架异常处理器本身已返回固定占位）
                return ToolCallResponse.of(request.getToolCallId(), request.getToolName(), storedResult);
            }
            recorder.finishToolCall(start, ToolPayloadPolicy.result(request.getToolName(), response.getResult()),
                    AiToolCall.STATUS_SUCCESS, null);
            return response;
        } catch (AiStreamCancelledException e) {
            // 客户端取消不是工具执行失败，直接透传，避免重复收尾/误记失败
            throw e;
        } catch (RuntimeException e) {
            String failureHint = ProductFactsTool.consumeFailureHint();
            boolean timeout = ERROR_CODE_TIMEOUT.equals(failureHint) || isTimeout(e.getMessage());
            recorder.finishToolCall(start, ToolPayloadPolicy.failureResult(timeout),
                    timeout ? AiToolCall.STATUS_TIMEOUT : AiToolCall.STATUS_FAIL,
                    timeout ? ERROR_CODE_TIMEOUT : ERROR_CODE_ERROR);
            throw e;
        }
    }

    /** 无采集器（如单测直接调用 / 非会话调用）：仍做入参校验与错误脱敏，避免内部详情外泄 */
    private ToolCallResponse interceptWithoutRecorder(ToolCallRequest request, ToolCallHandler handler,
                                                      ToolPayloadPolicy.ArgumentCheck check) {
        if (!check.valid()) {
            return invalidArgumentsResponse(request);
        }
        ToolCallResponse response = handler.call(effectiveRequest(request, check));
        String failureHint = ProductFactsTool.consumeFailureHint();
        if (response == null) {
            return null;
        }
        if (response.isError()) {
            boolean timeout = ERROR_CODE_TIMEOUT.equals(failureHint) || isTimeout(response.getResult());
            return errorResponse(request, timeout);
        }
        if (failureHint != null) {
            boolean timeout = ERROR_CODE_TIMEOUT.equals(failureHint);
            return ToolCallResponse.of(request.getToolCallId(), request.getToolName(),
                    ToolPayloadPolicy.result(request.getToolName(), response.getResult()));
        }
        return response;
    }

    private static ToolCallRequest effectiveRequest(ToolCallRequest request, ToolPayloadPolicy.ArgumentCheck check) {
        if (check.executable() == null || check.executable().equals(request.getArguments())) {
            return request;
        }
        return ToolCallRequest.builder(request).arguments(check.executable()).build();
    }

    private static ToolCallResponse errorResponse(ToolCallRequest request, boolean timeout) {
        return ToolCallResponse.error(request.getToolCallId(), request.getToolName(),
                ToolPayloadPolicy.failureResult(timeout));
    }

    /** 非法入参：SSE / 账本与返回模型的错误语义统一为固定占位 [工具参数无效]，不执行工具 */
    private static ToolCallResponse invalidArgumentsResponse(ToolCallRequest request) {
        return ToolCallResponse.error(request.getToolCallId(), request.getToolName(),
                ToolPayloadPolicy.invalidArgumentsResult());
    }

    private AiTurnRecorder recorder(ToolCallRequest request) {
        if (request == null || request.getContext() == null) {
            return null;
        }
        Map<String, Object> context = request.getContext();
        Long turnId = parseLong(context.get(AiRunMetadata.TURN_ID));
        return recorderRegistry.find(turnId);
    }

    private static boolean hasTimeoutCause(Throwable error) {
        Throwable current = error;
        while (current != null && current.getCause() != current) {
            if (isTimeout(current.getMessage())) {
                return true;
            }
            current = current.getCause();
        }
        return false;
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

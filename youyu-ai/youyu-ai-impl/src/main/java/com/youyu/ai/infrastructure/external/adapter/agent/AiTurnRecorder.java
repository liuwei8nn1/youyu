package com.youyu.ai.infrastructure.external.adapter.agent;

import com.youyu.ai.domain.model.AiStreamCancelledException;
import com.youyu.ai.domain.model.AiToolCall;
import com.youyu.ai.domain.model.ChatStreamEvent;
import com.youyu.ai.domain.model.ModelCallUsage;
import com.youyu.common.util.JacksonJsonUtil;
import com.youyu.common.util.StringUtil;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * 单轮会话的内存采集器：拦截器只往这里追加模型调用 usage / 思考增量 / 工具调用快照，
 * 不直接写数据库；Agent 结束后由应用层统一落库。
 */
@Slf4j
class AiTurnRecorder {

    private final Long turnId;
    private final Long conversationId;
    private final Long userId;
    private final Consumer<ChatStreamEvent> onEvent;
    private final int sseResultMaxChars;

    private static final String ERROR_CODE_TIMEOUT = "TOOL_TIMEOUT";

    private final List<ModelCallSnapshot> modelCalls = new ArrayList<>();
    private final List<ModelCallSnapshot> summaryCalls = new ArrayList<>();
    private final List<AiToolCall> toolCalls = new ArrayList<>();
    private final List<ToolCallStart> activeToolCalls = new ArrayList<>();
    private final StringBuilder reasoning = new StringBuilder();
    private final AtomicInteger modelCallSeq = new AtomicInteger();
    private final AtomicInteger toolCallSeq = new AtomicInteger();
    /** 本轮已收尾（正常结束或超时退出）：之后迟到的工具回调一律忽略，不再下发 SSE / 写账本 */
    private boolean closed;

    AiTurnRecorder(Long turnId, Long conversationId, Long userId, Consumer<ChatStreamEvent> onEvent,
                   int sseResultMaxChars) {
        this.turnId = turnId;
        this.conversationId = conversationId;
        this.userId = userId;
        this.onEvent = onEvent;
        this.sseResultMaxChars = Math.max(1, sseResultMaxChars);
    }

    synchronized ModelCallState beginModelCall(String providerCode, String model, int inputPricePer1k,
                                               int outputPricePer1k) {
        return new ModelCallState(modelCallSeq.incrementAndGet(), providerCode, model,
                inputPricePer1k, outputPricePer1k, System.currentTimeMillis());
    }

    /**
     * 采集流式 usage。实测 DashScope（OpenAI 兼容模式）只在最后一个 chunk 返回整轮 usage，
     * 其它兼容实现可能每 chunk 返回累计值；这里按累计口径取最大值，兼容这两种返回。
     */
    synchronized void acceptUsage(ModelCallState state, Integer promptTokens, Integer completionTokens) {
        if (state == null) {
            return;
        }
        if (promptTokens != null && promptTokens > state.promptTokens) {
            state.promptTokens = promptTokens;
        }
        if (completionTokens != null && completionTokens > state.completionTokens) {
            state.completionTokens = completionTokens;
        }
    }

    /**
     * 追加思考内容。按厂商声明的 {@code reasoningMode} 处理：
     * {@code CUMULATIVE} 每 chunk 是累计全文，只取新增后缀；{@code DELTA} 每 chunk 都是新增片段，直接追加；
     * 未声明或值不合法时回落前缀启发式（兼容未配置口径的厂商）。
     */
    synchronized void appendReasoning(ModelCallState state, String chunk) {
        appendReasoning(state, chunk, null);
    }

    synchronized void appendReasoning(ModelCallState state, String chunk, String reasoningMode) {
        if (chunk == null || chunk.isEmpty()) {
            return;
        }
        String delta = reasoningDelta(state, chunk, ReasoningMode.parse(reasoningMode));
        if (delta.isEmpty()) {
            return;
        }
        reasoning.append(delta);
        emit(ChatStreamEvent.reasoningDelta(delta));
    }

    private static String reasoningDelta(ModelCallState state, String chunk, ReasoningMode mode) {
        if (mode == ReasoningMode.DELTA) {
            if (state != null) {
                state.lastReasoning = state.lastReasoning + chunk;
            }
            return chunk;
        }
        if (mode == ReasoningMode.CUMULATIVE) {
            return cumulativeReasoningDelta(state, chunk);
        }
        return heuristicReasoningDelta(state, chunk);
    }

    private static String cumulativeReasoningDelta(ModelCallState state, String chunk) {
        String previous = state == null ? "" : state.lastReasoning;
        if (previous.isEmpty()) {
            if (state != null) {
                state.lastReasoning = chunk;
            }
            return chunk;
        }
        if (previous.startsWith(chunk)) {
            return "";
        }
        if (chunk.startsWith(previous)) {
            if (state != null) {
                state.lastReasoning = chunk;
            }
            return chunk.substring(previous.length());
        }
        // 口径异常（如厂商重排/裁剪快照）：按新快照只追加相对公共前缀的新增部分，避免整段重复
        int common = commonPrefixLength(previous, chunk);
        if (state != null) {
            state.lastReasoning = chunk;
        }
        return chunk.substring(common);
    }

    private static String heuristicReasoningDelta(ModelCallState state, String chunk) {
        String previous = state == null ? "" : state.lastReasoning;
        if (previous.isEmpty()) {
            if (state != null) {
                state.lastReasoning = chunk;
            }
            return chunk;
        }
        if (chunk.equals(previous) || previous.startsWith(chunk)) {
            return "";
        }
        if (chunk.startsWith(previous)) {
            if (state != null) {
                state.lastReasoning = chunk;
            }
            return chunk.substring(previous.length());
        }
        // 增量口径：当前 chunk 与之前累计内容不构成前缀关系，直接当作新增片段
        if (state != null) {
            state.lastReasoning = previous + chunk;
        }
        return chunk;
    }

    private static int commonPrefixLength(String left, String right) {
        int limit = Math.min(left.length(), right.length());
        int index = 0;
        while (index < limit && left.charAt(index) == right.charAt(index)) {
            index++;
        }
        return index;
    }

    /** 摘要调用独立记账：它不是流式正文调用，由 SummaryChatModel 通过 SummaryUsageTracker 写入 */
    synchronized void recordSummaryCall(String providerCode, String model, int promptTokens, int completionTokens,
                                        int inputPricePer1k, int outputPricePer1k, long elapsedMs) {
        if (promptTokens <= 0 && completionTokens <= 0) {
            return;
        }
        summaryCalls.add(new ModelCallSnapshot(providerCode, model, promptTokens, completionTokens,
                inputPricePer1k, outputPricePer1k, Math.max(0L, elapsedMs), true, null));
    }

    synchronized void finishModelCall(ModelCallState state, boolean success, String errorCode) {
        if (state == null || state.finished) {
            return;
        }
        state.finished = true;
        long elapsedMs = Math.max(0L, System.currentTimeMillis() - state.startMs);
        modelCalls.add(new ModelCallSnapshot(state.providerCode, state.model, state.promptTokens,
                state.completionTokens, state.inputPricePer1k, state.outputPricePer1k, elapsedMs, success,
                errorCode));
    }

    synchronized ToolCallStart beginToolCall(String toolCallId, String toolName, String arguments) {
        int callIndex = toolCallSeq.incrementAndGet();
        ToolCallStart start = new ToolCallStart(callIndex, toolCallId, toolName, arguments,
                System.currentTimeMillis());
        if (closed) {
            // 超时退出后迟到的工具启动：不再下发 SSE，后续 finish 也会被忽略
            start.finished = true;
            return start;
        }
        // 先下发 tool_call 再登记活动工具：客户端取消导致事件发送失败时还没进入工具执行阶段，
        // 不能留在 activeToolCalls 里被外层收尾误记为 TOOL_TIMEOUT
        emit(ChatStreamEvent.toolCall(callIndex, toolCallId, toolName, arguments));
        activeToolCalls.add(start);
        return start;
    }

    synchronized void finishToolCall(ToolCallStart start, String result, int status, String errorCode) {
        if (start == null || start.finished) {
            return;
        }
        if (closed) {
            start.finished = true;
            activeToolCalls.remove(start);
            return;
        }
        start.finished = true;
        activeToolCalls.remove(start);
        completeToolCall(start, result, status, errorCode);
    }

    /**
     * 外层流超时 / 异常退出时收尾所有已开始但未完成的工具调用：
     * 以固定超时占位写入工具记录并补发一次 tool_result，避免迟到的真实结果丢失 / 重复，
     * 同时关闭采集器抑制后续迟到回调。
     */
    synchronized void abortUnfinishedToolCalls() {
        for (ToolCallStart start : new ArrayList<>(activeToolCalls)) {
            if (!start.finished) {
                start.finished = true;
                try {
                    completeToolCall(start, ToolPayloadPolicy.failureResult(true),
                            AiToolCall.STATUS_TIMEOUT, ERROR_CODE_TIMEOUT);
                } catch (AiStreamCancelledException e) {
                    // 客户端已取消：记录已收尾，继续关闭采集器抑制后续事件
                }
            }
        }
        activeToolCalls.clear();
        closed = true;
    }

    synchronized void close() {
        closed = true;
    }

    private void completeToolCall(ToolCallStart start, String result, int status, String errorCode) {
        long elapsedMs = Math.max(0L, System.currentTimeMillis() - start.startMs);
        toolCalls.add(new AiToolCall(null, turnId, conversationId, userId, start.callIndex, start.toolCallId,
                start.toolName, toJsonColumn(start.arguments), toJsonColumn(result), status, errorCode,
                elapsedMs, null));
        boolean truncated = result != null && result.codePointCount(0, result.length()) > sseResultMaxChars;
        String sseResult = truncated ? StringUtil.truncate(result, sseResultMaxChars) : result;
        emit(ChatStreamEvent.toolResult(start.callIndex, start.toolCallId, start.toolName, status, errorCode,
                elapsedMs, sseResult, truncated));
    }

    synchronized String reasoning() {
        return reasoning.toString();
    }

    synchronized boolean hasReasoning() {
        return !reasoning.isEmpty();
    }

    synchronized boolean hasOutput(String answer) {
        return (answer != null && !answer.isEmpty()) || !reasoning.isEmpty();
    }

    synchronized List<AiToolCall> toolCalls() {
        List<AiToolCall> copy = new ArrayList<>(toolCalls);
        copy.sort(Comparator.comparingInt(AiToolCall::getCallIndex));
        return List.copyOf(copy);
    }

    synchronized List<ModelCallUsage> modelCalls() {
        List<ModelCallUsage> result = new ArrayList<>(modelCalls.size());
        for (ModelCallSnapshot call : modelCalls) {
            result.add(new ModelCallUsage(call.providerCode, call.model, call.promptTokens,
                    call.completionTokens, call.inputPricePer1k, call.outputPricePer1k, call.elapsedMs,
                    call.success, call.errorCode));
        }
        return List.copyOf(result);
    }

    synchronized int promptTokens() {
        int total = 0;
        for (ModelCallSnapshot call : modelCalls) {
            total += call.promptTokens;
        }
        return total;
    }

    synchronized int completionTokens() {
        int total = 0;
        for (ModelCallSnapshot call : modelCalls) {
            total += call.completionTokens;
        }
        return total;
    }

    synchronized List<ModelCallUsage> summaryCalls() {
        List<ModelCallUsage> result = new ArrayList<>(summaryCalls.size());
        for (ModelCallSnapshot call : summaryCalls) {
            result.add(new ModelCallUsage(call.providerCode, call.model, call.promptTokens,
                    call.completionTokens, call.inputPricePer1k, call.outputPricePer1k, call.elapsedMs,
                    call.success, call.errorCode));
        }
        return List.copyOf(result);
    }

    synchronized int summaryPromptTokens() {
        int total = 0;
        for (ModelCallSnapshot call : summaryCalls) {
            total += call.promptTokens;
        }
        return total;
    }

    synchronized int summaryCompletionTokens() {
        int total = 0;
        for (ModelCallSnapshot call : summaryCalls) {
            total += call.completionTokens;
        }
        return total;
    }

    private void emit(ChatStreamEvent event) {
        if (onEvent == null) {
            return;
        }
        try {
            onEvent.accept(event);
        } catch (AiStreamCancelledException e) {
            throw e;
        } catch (Exception e) {
            log.debug("AI 流式事件发送失败（客户端可能已断开）: turnId={}, type={}", turnId, event.type(), e);
        }
    }

    private static String toJsonColumn(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return JacksonJsonUtil.isValidJson(raw) ? raw : JacksonJsonUtil.toJson(raw);
    }

    static final class ModelCallState {
        private final int index;
        private final String providerCode;
        private final String model;
        private final int inputPricePer1k;
        private final int outputPricePer1k;
        private final long startMs;
        private int promptTokens;
        private int completionTokens;
        private String lastReasoning = "";
        private boolean finished;

        private ModelCallState(int index, String providerCode, String model, int inputPricePer1k,
                               int outputPricePer1k, long startMs) {
            this.index = index;
            this.providerCode = providerCode;
            this.model = model;
            this.inputPricePer1k = inputPricePer1k;
            this.outputPricePer1k = outputPricePer1k;
            this.startMs = startMs;
        }

        int index() {
            return index;
        }
    }

    static final class ToolCallStart {
        private final int callIndex;
        private final String toolCallId;
        private final String toolName;
        private final String arguments;
        private final long startMs;
        private boolean finished;

        private ToolCallStart(int callIndex, String toolCallId, String toolName, String arguments, long startMs) {
            this.callIndex = callIndex;
            this.toolCallId = toolCallId;
            this.toolName = toolName;
            this.arguments = arguments;
            this.startMs = startMs;
        }
    }

    private record ModelCallSnapshot(String providerCode, String model, int promptTokens, int completionTokens,
                                     int inputPricePer1k, int outputPricePer1k, long elapsedMs, boolean success,
                                     String errorCode) {
    }
}
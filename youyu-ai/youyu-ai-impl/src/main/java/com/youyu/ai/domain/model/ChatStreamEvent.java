package com.youyu.ai.domain.model;

import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * 发消息过程中的流式事件（领域层 → 接口层的统一出口）。
 * <p>
 * 应用层只产出这些事件，Controller 负责把它们转成 SSE 的 {@code event:} 帧；
 * 这样应用层不依赖 Spring WebFlux / SseEmitter，也便于单测断言事件序列。
 *
 * @param type           事件类型：meta / delta / reasoning_delta / tool_call / tool_result / sources / done / error
 * @param text           增量文本（delta / reasoning_delta 时有值）
 * @param sources        引用来源（sources 时有值；本轮无片段时为空列表）
 * @param answer         完整回答（done 时有值）
 * @param message        错误信息（error 时有值）
 * @param conversationId 会话 ID（meta 时有值）
 * @param callIndex      轮内工具调用序号（tool_call / tool_result 时有值）
 * @param toolCallId     模型工具调用 ID（tool_call / tool_result 时有值）
 * @param toolName       工具名（tool_call / tool_result 时有值）
 * @param arguments      工具入参 JSON 文本（tool_call 时有值）
 * @param status         工具状态：0失败 1成功 2超时（tool_result 时有值）
 * @param errorCode      工具失败/超时错误码（tool_result 时有值）
 * @param elapsedMs      工具耗时（tool_result 时有值）
 * @param result         工具结果（tool_result 时有值，可能已截断）
 * @param truncated      工具结果是否截断（tool_result 时有值）
 * @param messageId      落库后的 assistant 消息 ID（done 时有值，供前端展开工具结果）
 * @param turnId         轮次 ID（meta 时有值，失败时 H5 用它作为 retryTurnId 重试同一轮）
 */
public record ChatStreamEvent(String type, @Nullable String text, @Nullable List<?> sources,
                              @Nullable String answer, @Nullable String message,
                              @Nullable Long conversationId, @Nullable Integer callIndex,
                              @Nullable String toolCallId, @Nullable String toolName,
                              @Nullable String arguments, @Nullable Integer status,
                              @Nullable String errorCode, @Nullable Long elapsedMs,
                              @Nullable String result, @Nullable Boolean truncated,
                              @Nullable Long messageId, @Nullable Long turnId) {

    /** 会话身份事件（首个事件，携带真实 conversationId） */
    public static final String TYPE_META = "meta";
    /** 回答正文增量 */
    public static final String TYPE_DELTA = "delta";
    /** 思考内容增量（后端已兼容累计口径，只推新增部分） */
    public static final String TYPE_REASONING_DELTA = "reasoning_delta";
    /** 工具调用开始 */
    public static final String TYPE_TOOL_CALL = "tool_call";
    /** 工具调用结果 */
    public static final String TYPE_TOOL_RESULT = "tool_result";
    /** 引用来源列表（落库后发送） */
    public static final String TYPE_SOURCES = "sources";
    /** 正常结束（落库后发送，带完整回答与 messageId） */
    public static final String TYPE_DONE = "done";
    /** 错误终止 */
    public static final String TYPE_ERROR = "error";

    /** 会话身份事件：必须是第一个事件，先于任何 delta */
    public static ChatStreamEvent meta(long conversationId, long turnId) {
        return new ChatStreamEvent(TYPE_META, null, null, null, null, conversationId,
                null, null, null, null, null, null, null, null, null, null, turnId);
    }

    public static ChatStreamEvent delta(String text) {
        return new ChatStreamEvent(TYPE_DELTA, text, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null);
    }

    public static ChatStreamEvent reasoningDelta(String text) {
        return new ChatStreamEvent(TYPE_REASONING_DELTA, text, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null);
    }

    public static ChatStreamEvent toolCall(int callIndex, String toolCallId, String toolName, String arguments) {
        return new ChatStreamEvent(TYPE_TOOL_CALL, null, null, null, null, null,
                callIndex, toolCallId, toolName, arguments, null, null, null, null, null, null, null);
    }

    public static ChatStreamEvent toolResult(int callIndex, String toolCallId, String toolName, int status,
                                             String errorCode, long elapsedMs, String result, boolean truncated) {
        return new ChatStreamEvent(TYPE_TOOL_RESULT, null, null, null, null, null,
                callIndex, toolCallId, toolName, null, status, errorCode, elapsedMs, result, truncated, null, null);
    }

    public static ChatStreamEvent sources(List<?> sources) {
        return new ChatStreamEvent(TYPE_SOURCES, null, sources, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null);
    }

    public static ChatStreamEvent done(String answer) {
        return done(answer, null);
    }

    public static ChatStreamEvent done(String answer, Long messageId) {
        return new ChatStreamEvent(TYPE_DONE, null, null, answer, null, null,
                null, null, null, null, null, null, null, null, null, messageId, null);
    }

    public static ChatStreamEvent error(String message) {
        return new ChatStreamEvent(TYPE_ERROR, null, null, null, message, null,
                null, null, null, null, null, null, null, null, null, null, null);
    }
}
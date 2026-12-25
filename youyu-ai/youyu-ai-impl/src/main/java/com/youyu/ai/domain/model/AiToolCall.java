package com.youyu.ai.domain.model;

import lombok.Getter;

import java.time.LocalDateTime;

/**
 * AI 工具调用明细（一次工具调用一行，对应 {@code yy_ai_tool_call}）。
 */
@Getter
public class AiToolCall {

    /** 工具调用状态：失败 */
    public static final int STATUS_FAIL = 0;
    /** 工具调用状态：成功 */
    public static final int STATUS_SUCCESS = 1;
    /** 工具调用状态：超时 */
    public static final int STATUS_TIMEOUT = 2;

    /** 主键 ID */
    private final Long id;
    /** 所属轮次 ID（yy_ai_turn.id） */
    private final Long turnId;
    /** 所属会话 ID */
    private final Long conversationId;
    /** 所属用户 ID */
    private final Long userId;
    /** 轮内工具调用序号（从 1 起，按进入拦截器顺序分配，不跳号） */
    private final int callIndex;
    /** 模型生成的工具调用 ID */
    private final String toolCallId;
    /** 工具名 */
    private final String toolName;
    /** 工具入参 JSON 文本 */
    private final String arguments;
    /** 工具结果 JSON 文本（阶段 C 接入工具后按脱敏白名单处理） */
    private final String result;
    /** 工具调用状态：0 失败 / 1 成功 / 2 超时 */
    private final int status;
    /** 失败/超时的错误码 */
    private final String errorCode;
    /** 工具执行耗时（毫秒） */
    private final long elapsedMs;
    /** 创建时间 */
    private final LocalDateTime createTime;

    public AiToolCall(Long id, Long turnId, Long conversationId, Long userId, int callIndex, String toolCallId,
                      String toolName, String arguments, String result, int status, String errorCode,
                      long elapsedMs, LocalDateTime createTime) {
        this.id = id;
        this.turnId = turnId;
        this.conversationId = conversationId;
        this.userId = userId;
        this.callIndex = callIndex;
        this.toolCallId = toolCallId;
        this.toolName = toolName;
        this.arguments = arguments;
        this.result = result;
        this.status = status;
        this.errorCode = errorCode;
        this.elapsedMs = elapsedMs;
        this.createTime = createTime;
    }
}
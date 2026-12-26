package com.youyu.ai.domain.service;

import com.youyu.ai.domain.model.ChatRunRequest;
import com.youyu.ai.domain.model.ChatRunResult;
import com.youyu.ai.domain.model.ChatStreamEvent;

import java.util.function.Consumer;

/**
 * 会话执行端口：在指定会话中流式回答一次。
 * <p>
 * 会话上下文（threadId 对应的 Agent 状态）由实现方维护；应用层只负责会话业务规则、
 * 记录与事务。实现方不在内部换模型重试：首段输出前失败恢复状态并抛出（由 H5 复用同一轮重试并重新计算路由），
 * 已有输出后中断抛 {@link com.youyu.ai.domain.model.AiStreamAbortedException}。
 */
public interface ConversationAgent {

    /** 会话执行线程标识前缀；同一用户同一会话跨轮复用同一 threadId */
    String THREAD_ID_PREFIX = "ai-chat/";

    /**
     * 执行一次流式回答：增量文本通过 {@code onEvent} 回调（只发 delta 事件），
     * 完整成功返回结果；失败抛异常（首段输出前失败为原始异常，输出后中断为
     * {@link com.youyu.ai.domain.model.AiStreamAbortedException}）。
     */
    ChatRunResult stream(ChatRunRequest request, Consumer<ChatStreamEvent> onEvent);

    /** 会话对应的 Agent 状态线程标识 */
    static String threadId(Long userId, Long conversationId) {
        return THREAD_ID_PREFIX + userId + "/" + conversationId;
    }
}
package com.youyu.ai.domain.service;

/**
 * 会话 Agent 状态清理端口：删除会话后清掉该会话对应的检查点与线程行。
 */
public interface ConversationStateStore {

    /** 按 threadId 定向清除 Agent 状态（检查点正文与线程行）；失败抛运行时异常，由调用方记日志 */
    void clear(String threadId);
}
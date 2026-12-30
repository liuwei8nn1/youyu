package com.youyu.ai.domain.model;

import java.util.List;

/**
 * 一次会话流式回答的输入。
 * <p>
 * 只带本轮新增信息：会话上下文由会话执行端（ReactAgent 状态）维护，
 * 系统提示与商品锚点按本轮请求携带，不写进共享的 Agent 实例。
 * 评测导入多轮用例时通过 {@code history} 传入完整历史，避免模型逐轮重生成导入的助手回答。
 *
 * @param userId         登录用户 ID（用于生成会话 threadId）
 * @param conversationId 会话 ID（归属校验已在应用层完成）
 * @param turnId         本轮轮次 ID（yy_ai_turn.id，用于模型/工具采集归属）
 * @param question       本轮用户提问
 * @param productId      本轮商品上下文，可为空
 * @param systemPrompt   本轮系统提示（含商品锚点）
 * @param target         执行目标模型解析结果
 * @param policy         模型级上下文与摘要策略
 * @param history        本轮之前的历史对话（普通会话由 Agent 状态维护，评测按用例导入）
 */
public record ChatRunRequest(Long userId, Long conversationId, Long turnId, String question,
                             Long productId, String systemPrompt, ChatTarget target,
                             ConversationPolicy policy, List<ChatHistoryTurn> history) {

    public ChatRunRequest {
        history = history == null ? List.of() : List.copyOf(history);
    }

    /** 未指定模型策略时的默认值 */
    public ChatRunRequest(Long userId, Long conversationId, Long turnId, String question,
                          Long productId, String systemPrompt, ChatTarget target) {
        this(userId, conversationId, turnId, question, productId, systemPrompt, target,
                ConversationPolicy.defaults(), List.of());
    }

    /** 指定模型策略、无额外导入历史（普通在线会话） */
    public ChatRunRequest(Long userId, Long conversationId, Long turnId, String question,
                          Long productId, String systemPrompt, ChatTarget target,
                          ConversationPolicy policy) {
        this(userId, conversationId, turnId, question, productId, systemPrompt, target, policy, List.of());
    }
}
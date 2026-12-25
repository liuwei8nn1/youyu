package com.youyu.ai.domain.model;

/**
 * 规划器历史上下文中的一轮对话。
 *
 * @param userContent      用户提问
 * @param assistantContent 助手回答；上一轮回答失败/未生成时为空
 */
public record ChatHistoryTurn(String userContent, String assistantContent) {
}
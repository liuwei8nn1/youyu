package com.youyu.ai.domain.query;

import java.time.LocalDateTime;

/**
 * AI 会话追踪列表查询条件（管理端只读观测，含已删除会话）。
 */
public record AiConversationQuery(Long userId, String keyword, Integer status,
                                  LocalDateTime startTime, LocalDateTime endTime) {
}
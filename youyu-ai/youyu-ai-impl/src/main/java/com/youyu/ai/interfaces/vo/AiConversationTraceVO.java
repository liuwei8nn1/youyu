package com.youyu.ai.interfaces.vo;

import com.youyu.ai.domain.model.Conversation;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * AI 会话追踪列表项 VO（管理端只读观测，含已删除会话）。
 */
@Data
public class AiConversationTraceVO {

    private Long id;
    private Long userId;
    private String title;
    private Integer status;
    private Integer turnCount;
    private LocalDateTime lastMessageAt;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

    public static AiConversationTraceVO of(Conversation conversation) {
        AiConversationTraceVO vo = new AiConversationTraceVO();
        vo.setId(conversation.getId());
        vo.setUserId(conversation.getUserId());
        vo.setTitle(conversation.getTitle());
        vo.setStatus(conversation.getStatus());
        vo.setTurnCount(conversation.getTurnCount());
        vo.setLastMessageAt(conversation.getLastMessageAt());
        vo.setCreateTime(conversation.getCreateTime());
        vo.setUpdateTime(conversation.getUpdateTime());
        return vo;
    }
}
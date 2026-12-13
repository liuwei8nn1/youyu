package com.youyu.ai.interfaces.vo;

import com.youyu.ai.domain.model.Conversation;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 会话列表项 VO。
 */
@Data
public class ConversationVO {

    private Long id;
    private String title;
    private int turnCount;
    private LocalDateTime lastMessageAt;
    private LocalDateTime createTime;

    public static ConversationVO of(Conversation conversation) {
        ConversationVO vo = new ConversationVO();
        vo.setId(conversation.getId());
        vo.setTitle(conversation.getTitle());
        vo.setTurnCount(conversation.getTurnCount());
        vo.setLastMessageAt(conversation.getLastMessageAt());
        vo.setCreateTime(conversation.getCreateTime());
        return vo;
    }
}

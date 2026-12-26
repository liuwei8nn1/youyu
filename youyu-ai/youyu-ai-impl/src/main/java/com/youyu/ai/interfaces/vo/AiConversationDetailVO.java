package com.youyu.ai.interfaces.vo;

import com.youyu.ai.domain.model.Conversation;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * AI 会话追踪详情 VO：会话基本信息 + 按时间顺序的全部轮次追踪。
 */
@Data
public class AiConversationDetailVO {

    private Long id;
    private Long userId;
    private String title;
    private Integer status;
    private Integer turnCount;
    private LocalDateTime lastMessageAt;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
    private List<AiTurnTraceVO> turns;

    public static AiConversationDetailVO of(Conversation conversation, List<AiTurnTraceVO> turns) {
        AiConversationDetailVO vo = new AiConversationDetailVO();
        vo.setId(conversation.getId());
        vo.setUserId(conversation.getUserId());
        vo.setTitle(conversation.getTitle());
        vo.setStatus(conversation.getStatus());
        vo.setTurnCount(conversation.getTurnCount());
        vo.setLastMessageAt(conversation.getLastMessageAt());
        vo.setCreateTime(conversation.getCreateTime());
        vo.setUpdateTime(conversation.getUpdateTime());
        vo.setTurns(turns == null ? List.of() : turns);
        return vo;
    }
}
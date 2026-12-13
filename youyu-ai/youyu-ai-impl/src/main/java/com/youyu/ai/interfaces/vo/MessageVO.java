package com.youyu.ai.interfaces.vo;

import com.youyu.ai.domain.model.ChatMessage;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 会话消息 VO。
 */
@Data
public class MessageVO {

    private Long id;
    private String role;
    private String content;
    private Long productId;
    private String sources;
    private LocalDateTime createTime;

    public static MessageVO of(ChatMessage message) {
        MessageVO vo = new MessageVO();
        vo.setId(message.getId());
        vo.setRole(message.getRole());
        vo.setContent(message.getContent());
        vo.setProductId(message.getProductId());
        vo.setSources(message.getSources());
        vo.setCreateTime(message.getCreateTime());
        return vo;
    }
}

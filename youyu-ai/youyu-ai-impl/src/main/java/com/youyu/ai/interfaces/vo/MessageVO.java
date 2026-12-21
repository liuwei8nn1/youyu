package com.youyu.ai.interfaces.vo;

import com.youyu.ai.domain.model.ChatMessage;
import com.youyu.common.util.JacksonJsonUtil;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 会话消息 VO。
 * <p>
 * {@code sources} 是结构化来源列表（消息表里仍是 JSON 文本，在这里反序列化）；
 * 历史消息没有来源时是空列表，前端直接渲染，不再自己 parse。
 */
@Data
public class MessageVO {

    private Long id;
    private String role;
    private String content;
    private Long productId;
    private List<KnowledgeSourceVO> sources;
    private LocalDateTime createTime;

    public static MessageVO of(ChatMessage message) {
        MessageVO vo = new MessageVO();
        vo.setId(message.getId());
        vo.setRole(message.getRole());
        vo.setContent(message.getContent());
        vo.setProductId(message.getProductId());
        vo.setSources(JacksonJsonUtil.toList(message.getSources(), KnowledgeSourceVO.class));
        vo.setCreateTime(message.getCreateTime());
        return vo;
    }
}

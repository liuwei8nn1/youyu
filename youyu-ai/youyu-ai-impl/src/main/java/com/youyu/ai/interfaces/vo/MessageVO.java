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
 * {@code reasoningContent} 为思考内容，{@code toolCalls} 为该轮工具调用摘要（完整结果按需展开）；
 * 历史消息没有来源/思考/工具时分别为空列表或空字符串，前端直接渲染，不再自己 parse。
 */
@Data
public class MessageVO {

    /** 消息 ID */
    private Long id;
    /** 角色：user / assistant */
    private String role;
    /** 消息正文 */
    private String content;
    /** 思考内容（无则为空字符串） */
    private String reasoningContent;
    /** 商品上下文 ID（可为空） */
    private Long productId;
    /** 引用来源列表（无则为空列表） */
    private List<KnowledgeSourceVO> sources;
    /** 该轮工具调用摘要（仅 assistant 挂载；无则为空列表） */
    private List<ToolCallVO> toolCalls;
    /** 创建时间 */
    private LocalDateTime createTime;

    public static MessageVO of(ChatMessage message) {
        return of(message, null, List.of());
    }

    /**
     * @param productId 本轮商品上下文 ID（从同轮 {@code yy_ai_turn.context_snapshot} 取，消息表不再存）
     */
    public static MessageVO of(ChatMessage message, Long productId, List<ToolCallVO> toolCalls) {
        MessageVO vo = new MessageVO();
        vo.setId(message.getId());
        vo.setRole(message.getRole());
        vo.setContent(message.getContent());
        vo.setReasoningContent(message.getReasoningContent() == null ? "" : message.getReasoningContent());
        vo.setProductId(productId);
        vo.setSources(JacksonJsonUtil.toList(message.getSources(), KnowledgeSourceVO.class));
        vo.setToolCalls(toolCalls == null ? List.of() : toolCalls);
        vo.setCreateTime(message.getCreateTime());
        return vo;
    }
}
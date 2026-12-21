package com.youyu.ai.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.youyu.framework.datasource.mybatis.BaseDO;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * AI 会话消息持久化对象。
 * <p>
 * 消息只有追加与整段删除（删会话时级联），无更新入口；{@code sources} 是 JSON 文本，不映射成实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("yy_ai_message")
public class ChatMessageDO extends BaseDO {

    public static final String CONVERSATION_ID = "conversation_id";
    public static final String REQUEST_ID = "request_id";
    public static final String ROLE = "role";
    public static final String CONTENT = "content";

    @Serial
    private static final long serialVersionUID = 1L;

    private Long conversationId;
    private Long userId;
    private String role;
    private String content;
    private Long productId;
    private String sources;
    private Integer promptTokens;
    private Integer completionTokens;
    private Long processingTimeMs;
    private String requestId;
}

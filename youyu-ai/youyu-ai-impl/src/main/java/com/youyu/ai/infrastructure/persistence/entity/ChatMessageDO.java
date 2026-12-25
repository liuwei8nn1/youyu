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
    public static final String TURN_ID = "turn_id";
    public static final String ROLE = "role";
    public static final String CONTENT = "content";
    public static final String REASONING_CONTENT = "reasoning_content";

    @Serial
    private static final long serialVersionUID = 1L;

    /** 所属会话 ID */
    private Long conversationId;
    /** 所属用户 ID */
    private Long userId;
    /** 所属轮次 ID（yy_ai_turn.id）；用户消息与同轮 assistant 消息共用 */
    private Long turnId;
    /** 角色：user / assistant */
    private String role;
    /** 消息正文；reasoning-only 的 assistant 消息为空字符串 */
    private String content;
    /** 思考内容（仅 assistant，可为空） */
    private String reasoningContent;
    /** 商品上下文 ID（可为空） */
    private Long productId;
    /** 引用来源 JSON 数组（仅 assistant） */
    private String sources;
    /** 输入 token（仅 assistant） */
    private Integer promptTokens;
    /** 输出 token（仅 assistant） */
    private Integer completionTokens;
    /** 本轮处理耗时（毫秒，仅 assistant） */
    private Long processingTimeMs;
}
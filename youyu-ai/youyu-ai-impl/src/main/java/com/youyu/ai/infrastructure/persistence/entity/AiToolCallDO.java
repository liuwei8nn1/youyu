package com.youyu.ai.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.youyu.framework.datasource.mybatis.BaseDO;
import com.youyu.framework.datasource.mybatis.JsonbStringTypeHandler;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * AI 工具调用明细持久化对象（对应 {@code yy_ai_tool_call}）。
 * <p>
 * 入参 / 结果列为 {@code JSONB}，用 {@code String} 承载并由 {@link JsonbStringTypeHandler} 转换。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "yy_ai_tool_call", autoResultMap = true)
public class AiToolCallDO extends BaseDO {

    public static final String TURN_ID = "turn_id";
    public static final String CONVERSATION_ID = "conversation_id";
    public static final String CALL_INDEX = "call_index";

    @Serial
    private static final long serialVersionUID = 1L;

    /** 所属轮次 ID（yy_ai_turn.id） */
    private Long turnId;
    /** 所属会话 ID */
    private Long conversationId;
    /** 所属用户 ID */
    private Long userId;
    /** 轮内工具调用序号（从 1 起，唯一且不跳号） */
    private Integer callIndex;
    /** 模型生成的工具调用 ID */
    private String toolCallId;
    /** 工具名 */
    private String toolName;
    /** 工具入参 JSON 文本 */
    @TableField(typeHandler = JsonbStringTypeHandler.class)
    private String arguments;
    /** 工具结果 JSON 文本（阶段 C 接入工具后按脱敏白名单处理） */
    @TableField(typeHandler = JsonbStringTypeHandler.class)
    private String result;
    /** 工具调用状态：0-失败，1-成功，2-超时 */
    private Integer status;
    /** 失败/超时的错误码 */
    private String errorCode;
    /** 工具执行耗时（毫秒） */
    private Long elapsedMs;
}
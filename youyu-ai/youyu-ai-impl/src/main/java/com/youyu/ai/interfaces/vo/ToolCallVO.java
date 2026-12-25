package com.youyu.ai.interfaces.vo;

import com.youyu.ai.domain.model.AiToolCall;
import com.youyu.common.util.StringUtil;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 历史消息中的工具调用 VO。
 */
@Data
public class ToolCallVO {

    /** 工具调用记录 ID */
    private Long id;
    /** 轮内工具调用序号（从 1 起） */
    private Integer callIndex;
    /** 模型生成的工具调用 ID */
    private String toolCallId;
    /** 工具名 */
    private String toolName;
    /** 工具入参 JSON 文本 */
    private String arguments;
    /** 工具结果文本（列表场景可能已截断） */
    private String result;
    /** 工具状态：0 失败 / 1 成功 / 2 超时 */
    private Integer status;
    /** 失败/超时的错误码 */
    private String errorCode;
    /** 工具执行耗时（毫秒） */
    private Long elapsedMs;
    /** 结果是否被截断 */
    private Boolean truncated;
    /** 创建时间 */
    private LocalDateTime createTime;

    public static ToolCallVO of(AiToolCall call) {
        return of(call, -1);
    }

    /**
     * @param maxChars 结果正文最大字符数；小于等于 0 表示不截断（完整明细接口）
     */
    public static ToolCallVO of(AiToolCall call, int maxChars) {
        ToolCallVO vo = new ToolCallVO();
        vo.setId(call.getId());
        vo.setCallIndex(call.getCallIndex());
        vo.setToolCallId(call.getToolCallId());
        vo.setToolName(call.getToolName());
        vo.setArguments(call.getArguments());
        String result = call.getResult();
        boolean truncated = maxChars > 0 && result != null
                && result.codePointCount(0, result.length()) > maxChars;
        vo.setResult(truncated ? StringUtil.truncate(result, maxChars) : result);
        vo.setStatus(call.getStatus());
        vo.setErrorCode(call.getErrorCode());
        vo.setElapsedMs(call.getElapsedMs());
        vo.setTruncated(truncated);
        vo.setCreateTime(call.getCreateTime());
        return vo;
    }
}
package com.youyu.framework.mq.enhancer.dlq;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 死信记录查询条件（运维页面用）。
 * <p>
 * 所有条件可空；服务名由服务端按当前应用自动追加，不接受调用方传入。
 */
@Data
public class DeadLetterQuery {

    /** 状态：0-待处理 1-重放成功 2-重放失败 3-已忽略（可空） */
    private Integer status;

    /** 来源类型：CONSUME=消费重试耗尽 / DELIVERY=投递失败快照（可空） */
    private String sourceType;

    /** Topic（模糊匹配，可空） */
    private String topic;

    /** 关键字：messageId / messageKey 模糊匹配（可空） */
    private String keyword;

    /** 进入死信时间下限（可空） */
    private LocalDateTime startTime;

    /** 进入死信时间上限（可空） */
    private LocalDateTime endTime;
}

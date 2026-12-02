package com.youyu.framework.mq.compensation.domain.query;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 补偿记录查询条件（运维页面用）。
 * <p>
 * 所有条件可空；服务名由服务端按当前应用自动追加，不接受调用方传入。
 */
@Data
public class CompensationQuery {

    /** 状态：0-待处理 1-处理中 2-成功 3-失败（可空） */
    private Integer status;

    /** Topic（模糊匹配，可空） */
    private String topic;

    /** 关键字：messageId / messageKey 模糊匹配（可空） */
    private String keyword;

    /** 创建时间下限（可空） */
    private LocalDateTime startTime;

    /** 创建时间上限（可空） */
    private LocalDateTime endTime;
}

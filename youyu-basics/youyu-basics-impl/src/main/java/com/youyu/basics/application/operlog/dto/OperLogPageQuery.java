package com.youyu.basics.application.operlog.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 操作日志分页查询条件。
 */
@Data
@Schema(description = "操作日志分页查询条件")
public class OperLogPageQuery {

    /** 业务模块（精确匹配，可空） */
    @Schema(description = "业务模块（精确匹配，可空）")
    private String module;

    /** 操作人身份ID（精确匹配，可空） */
    @Schema(description = "操作人身份ID（精确匹配，可空）")
    private Long operatorId;

    /** 操作人类型 0未知/1顾客/2员工（可空） */
    @Schema(description = "操作人类型 0未知/1顾客/2员工（可空）", allowableValues = {"0", "1", "2"})
    private Integer operatorType;

    /** 状态：1成功 0失败（可空） */
    @Schema(description = "状态")
    private Integer status;

    /** 操作 IP（精确匹配，可空） */
    @Schema(description = "操作 IP（精确匹配，可空）")
    private String ip;

    /** 起始时间（可空） */
    @Schema(description = "起始时间（可空）")
    private LocalDateTime startTime;

    /** 结束时间（可空） */
    @Schema(description = "结束时间（可空）")
    private LocalDateTime endTime;
}
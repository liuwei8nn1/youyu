package com.youyu.auth.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

/**
 * 登录日志分页查询条件（Web 入参）。
 */
@Data
@Schema(description = "登录日志分页查询条件（Web 入参）")
public class LoginLogQueryRequest {

    /** 登录名（模糊） */
    @Schema(description = "登录用户名")
    private String username;

    /** 来源 IP（模糊） */
    @Schema(description = "来源 IP（模糊）")
    private String ip;

    /** 是否成功：true-只看成功，false-只看失败，空-全部 */
    @Schema(description = "是否成功：true-只看成功，false-只看失败，空-全部")
    private Boolean success;

    /** 起始时间（含） */
    @Schema(description = "起始时间（含）")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private LocalDateTime startTime;

    /** 结束时间（含） */
    @Schema(description = "结束时间（含）")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private LocalDateTime endTime;
}

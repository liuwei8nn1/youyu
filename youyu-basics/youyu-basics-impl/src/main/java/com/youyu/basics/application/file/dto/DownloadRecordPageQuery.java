package com.youyu.basics.application.file.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 下载中心分页查询请求
 */
@Data
@Schema(description = "下载中心分页查询请求")
public class DownloadRecordPageQuery {

    /** 用户ID（可为空） */
    @Schema(description = "用户ID（可为空）")
    private Long userId;

    /** 主类型（可为空）：如 user / order / product */
    @Schema(description = "主类型（可为空）：如 user / order / product")
    private String type;

    /** 次类型（可为空） */
    @Schema(description = "次类型（可为空）")
    private String subType;
}

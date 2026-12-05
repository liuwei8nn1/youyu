package com.youyu.basics.api.file.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 下载记录返回 VO
 */
@Data
@Schema(description = "下载记录返回 VO")
public class DownloadRecordVO {

    /** 记录ID（String，对应数据库主键） */
    @Schema(description = "记录ID")
    private String id;

    /** 用户ID */
    @Schema(description = "用户ID")
    private Long userId;

    /** 导出文件名（含扩展名） */
    @Schema(description = "导出文件名（含扩展名）")
    private String filename;

    /** 下载地址（非落库字段：由 fileId 实时向文件服务换取，SUCCESS 状态才有值） */
    @Schema(description = "下载地址（SUCCESS 状态才有值）")
    private String url;

    /** 状态：GENERATING-生成中 / SUCCESS-成功 / FAIL-失败 */
    @Schema(description = "状态")
    private String status;

    /** 文件大小（字节） */
    @Schema(description = "文件大小（字节）")
    private Long size;

    /** 失败原因 */
    @Schema(description = "失败原因")
    private String failReason;

    /** 主类型（领域）：如 user / order / product */
    @Schema(description = "主类型（领域）")
    private String type;

    /** 次类型（可空）：如 user_export / user_import */
    @Schema(description = "次类型")
    private String subType;

    /** 备注（可空） */
    @Schema(description = "备注")
    private String remark;

    /** 关联文件ID（file 表，可为空） */
    @Schema(description = "关联文件ID")
    private String fileId;

    /** 创建时间 */
    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    /** 完成时间 */
    @Schema(description = "完成时间")
    private LocalDateTime finishTime;
}
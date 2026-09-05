package com.youyu.basics.api.file.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 下载记录返回 VO
 */
@Data
public class DownloadRecordVO {

    /** 记录ID（String，对应数据库主键） */
    private String id;

    /** 用户ID */
    private Long userId;

    /** 导出文件名（含扩展名） */
    private String filename;

    /** 下载地址（非落库字段：由 fileId 实时向文件服务换取，SUCCESS 状态才有值） */
    private String url;

    /**
     * 状态：GENERATING-生成中 / SUCCESS-成功 / FAIL-失败
     */
    private String status;

    /** 文件大小（字节） */
    private Long size;

    /** 失败原因 */
    private String failReason;

    /** 主类型（领域）：如 user / order / product */
    private String type;

    /** 次类型（可空）：如 user_export / user_import */
    private String subType;

    /** 备注（可空） */
    private String remark;

    /** 关联文件ID（file 表，可为空） */
    private String fileId;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 完成时间 */
    private LocalDateTime finishTime;
}
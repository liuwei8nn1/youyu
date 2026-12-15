package com.youyu.basics.domain.file.model;

import com.youyu.basics.api.constant.BasicsI18nKey;
import com.youyu.common.exception.GenericErrorCode;
import java.time.LocalDateTime;

import lombok.Getter;
import lombok.Setter;
import com.youyu.common.exception.BusinessFaultException;

/**
 * 下载记录领域模型（充血）。
 * <p>
 * 状态机：GENERATING → SUCCESS / FAIL。状态流转与守卫内聚在模型内；
 * 持久化对象（{@code DownloadRecordDO}）与领域模型的互转由 persistence 层 converter 负责。
 */
@Getter
public class DownloadRecord {

    /** 状态：生成中 */
    public static final String STATUS_GENERATING = "GENERATING";
    /** 状态：成功 */
    public static final String STATUS_SUCCESS = "SUCCESS";
    /** 状态：失败 */
    public static final String STATUS_FAIL = "FAIL";

    /** 记录ID（数据库主键） */
    @Setter
    private Long id;
    /** 用户ID */
    private Long userId;
    /** 导出文件名（含扩展名） */
    private String filename;
    /** 状态 */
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
    /** 关联文件ID（file 表，SUCCESS 必有） */
    private String fileId;
    /** 完成时间 */
    private LocalDateTime finishTime;
    /** 创建时间 */
    private LocalDateTime createTime;

    /**
     * 创建一条生成中的记录（新建入口）。
     */
    public static DownloadRecord create(Long userId, String filename, String type, String subType, String remark) {
        DownloadRecord record = new DownloadRecord();
        record.userId = userId;
        record.filename = filename;
        record.type = type;
        record.subType = subType;
        record.remark = remark;
        record.status = STATUS_GENERATING;
        return record;
    }

    /**
     * 从持久化状态重建领域模型（仅 persistence converter 使用）。
     */
    public static DownloadRecord restore(Long id, Long userId, String filename, String status, Long size,
                                         String failReason, String type, String subType, String remark,
                                         String fileId, LocalDateTime finishTime, LocalDateTime createTime) {
        DownloadRecord record = new DownloadRecord();
        record.id = id;
        record.userId = userId;
        record.filename = filename;
        record.status = status;
        record.size = size;
        record.failReason = failReason;
        record.type = type;
        record.subType = subType;
        record.remark = remark;
        record.fileId = fileId;
        record.finishTime = finishTime;
        record.createTime = createTime;
        return record;
    }

    /**
     * 标记成功：回写关联文件、大小与完成时间。
     * <p>
     * 幂等：重复回写同一 fileId 时静默忽略；状态冲突（FAIL 或回写不同文件）抛 {@link com.youyu.common.exception.BusinessFaultException}。
     */
    public void markSuccess(String fileId, Long size) {
        if (STATUS_SUCCESS.equals(this.status)) {
            if (fileId != null && fileId.equals(this.fileId)) {
                return;
            }
            throw BusinessFaultException.withKey(GenericErrorCode.STATE_NOT_ALLOWED, BasicsI18nKey.DOWNLOAD_RECORD_ALREADY_SUCCESS,  id);
        }
        if (!STATUS_GENERATING.equals(this.status)) {
            throw BusinessFaultException.withKey(GenericErrorCode.STATE_NOT_ALLOWED, BasicsI18nKey.DOWNLOAD_RECORD_STATUS_SUCCESS_NOT_ALLOWED,  id,  status);
        }
        this.status = STATUS_SUCCESS;
        this.fileId = fileId;
        this.size = size;
        this.finishTime = LocalDateTime.now();
    }

    /**
     * 标记失败：回写原因与完成时间。
     * <p>
     * 幂等：已是 FAIL 状态时静默忽略；SUCCESS 状态不允许回写失败。
     */
    public void markFail(String reason) {
        if (STATUS_FAIL.equals(this.status)) {
            return;
        }
        if (STATUS_SUCCESS.equals(this.status)) {
            throw BusinessFaultException.withKey(GenericErrorCode.STATE_NOT_ALLOWED, BasicsI18nKey.DOWNLOAD_RECORD_SUCCESS_FAIL_NOT_ALLOWED,  id);
        }
        this.status = STATUS_FAIL;
        this.failReason = reason;
        this.finishTime = LocalDateTime.now();
    }

}

package com.youyu.basics.api.file.dto;

import lombok.Data;

/**
 * 下载记录创建请求
 */
@Data
public class DownloadRecordRequest {

    /** 用户ID（可为空）*/
    private Long userId;

    /** 导出文件名（含扩展名） */
    private String filename;

    /** 主类型（领域，必填）：如 user / order / product */
    private String type;

    /** 次类型（可空）：如 user_export / user_import，用于细分来源 */
    private String subType;

    /** 备注（可空） */
    private String remark;

    public static DownloadRecordRequest of(Long userId, String filename, String type, String subType, String remark) {
        DownloadRecordRequest request = new DownloadRecordRequest();
        request.setUserId(userId);
        request.setFilename(filename);
        request.setType(type);
        request.setSubType(subType);
        request.setRemark(remark);
        return request;
    }

}
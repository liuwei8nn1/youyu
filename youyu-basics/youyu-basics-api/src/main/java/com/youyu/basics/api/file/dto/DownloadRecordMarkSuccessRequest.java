package com.youyu.basics.api.file.dto;

import lombok.Data;

/**
 * 下载记录成功回写请求
 */
@Data
public class DownloadRecordMarkSuccessRequest {

    /** 记录ID */
    private String id;

    /** 文件ID（file 表）；下载地址由下载中心凭 fileId 实时换取，不落库 URL */
    private String fileId;

    /** 文件大小（字节） */
    private Long size;

    public static DownloadRecordMarkSuccessRequest of(String id, String fileId, Long size) {
        DownloadRecordMarkSuccessRequest request = new DownloadRecordMarkSuccessRequest();
        request.id = id;
        request.fileId = fileId;
        request.size = size;
        return request;
    }

}

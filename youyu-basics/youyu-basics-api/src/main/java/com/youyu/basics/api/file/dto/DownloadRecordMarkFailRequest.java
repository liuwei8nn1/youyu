package com.youyu.basics.api.file.dto;

import lombok.Data;

/**
 * 下载记录失败回写请求
 */
@Data
public class DownloadRecordMarkFailRequest {

    /** 记录ID */
    private String id;

    /** 失败原因 */
    private String reason;

    public static DownloadRecordMarkFailRequest of(String id, String reason) {
        DownloadRecordMarkFailRequest request = new DownloadRecordMarkFailRequest();
        request.id = id;
        request.reason = reason;
        return request;
    }

}

package com.youyu.basics.api.file.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 下载记录失败回写请求
 */
@Data
@Schema(description = "下载记录失败回写请求")
public class DownloadRecordMarkFailRequest {

    /** 记录ID */
    @Schema(description = "记录ID")
    private String id;

    /** 失败原因 */
    @Schema(description = "失败原因")
    private String reason;

    public static DownloadRecordMarkFailRequest of(String id, String reason) {
        DownloadRecordMarkFailRequest request = new DownloadRecordMarkFailRequest();
        request.id = id;
        request.reason = reason;
        return request;
    }

}

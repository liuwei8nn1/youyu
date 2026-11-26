package com.youyu.basics.api.file.dto;

import lombok.Data;

/**
 * 文件信息（上传确认结果、下载记录换取地址、内部导出回执共用）。
 */
@Data
public class FileUploadResponse {

    /** 文件ID */
    private String fileId;

    /** 文件访问URL（由文件服务实时生成，不落库） */
    private String fileUrl;

    /** 文件名称 */
    private String fileName;

    /** 文件大小（字节） */
    private Long fileSize;

    /** MIME 类型 */
    private String contentType;

    /** 业务类型 */
    private String businessType;
}

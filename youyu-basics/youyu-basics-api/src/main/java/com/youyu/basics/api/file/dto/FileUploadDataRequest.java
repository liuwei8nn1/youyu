package com.youyu.basics.api.file.dto;

import lombok.Data;

/**
 * 文件字节上传请求（JSON 方式，传输文件内容）。
 * <p>
 * 适用于中等大小文件的跨服务（Feign）传输；超大文件建议改用 multipart 流式端点
 * {@code POST /api/v1/files/upload-bytes}。
 * 内容 byte[] 在 JSON 序列化时按 Base64 传输。
 */
@Data
public class FileUploadDataRequest {

    /** 文件名称 */
    private String fileName;

    /** 文件类型（MIME Type） */
    private String contentType;

    /** 业务类型（如：export、avatar、product等） */
    private String businessType;

    /** 文件内容（JSON 传输时按 Base64 编码） */
    private byte[] content;
}
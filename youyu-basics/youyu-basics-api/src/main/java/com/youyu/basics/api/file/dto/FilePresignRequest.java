package com.youyu.basics.api.file.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 上传预签名请求。
 * <p>
 * 客户端只声明「想传什么」，不参与决定存储位置：文件名仅用于提取扩展名，
 * objectKey 由服务端生成（{@code {businessType}/{userId}/{yyyyMM}/{fileId}{ext}}）。
 */
@Data
@Schema(description = "上传预签名请求")
public class FilePresignRequest {

    /** 原始文件名（仅用于取扩展名，服务端不信任其路径部分） */
    @Schema(description = "原始文件名（仅用于取扩展名，服务端不信任其路径部分）")
    private String fileName;

    /** 声明的大小（字节），用于预校验；实际上限以服务端配置为准 */
    @Schema(description = "声明的大小（字节），用于预校验；实际上限以服务端配置为准")
    private Long fileSize;

    /** 业务类型（如 avatar / product / export），同时作为 objectKey 的一级目录 */
    @Schema(description = "业务类型（如 avatar / product / export），同时作为 objectKey 的一级目录")
    private String businessType;
}

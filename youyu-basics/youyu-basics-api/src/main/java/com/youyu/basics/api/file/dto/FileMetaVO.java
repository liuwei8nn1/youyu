package com.youyu.basics.api.file.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 文件元信息（内部只读接口用）。
 * <p>
 * 供业务服务在写入 fileId 之前核对文件名 / 大小 / 类型；只返回已发布（PUBLISHED）的文件。
 */
@Data
@Schema(description = "文件元信息（内部只读接口用）")
public class FileMetaVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 文件ID（字符串形式，避免雪花 Long 在 JSON 里丢精度） */
    @Schema(description = "文件ID（字符串形式）")
    private String fileId;

    /** 原始文件名（含扩展名） */
    @Schema(description = "原始文件名")
    private String fileName;

    /** 文件大小（字节） */
    @Schema(description = "文件大小（字节）")
    private Long fileSize;

    /** MIME 类型 */
    @Schema(description = "MIME 类型")
    private String contentType;

    /** 小写扩展名（不含点，可空） */
    @Schema(description = "小写扩展名（不含点）")
    private String ext;
}
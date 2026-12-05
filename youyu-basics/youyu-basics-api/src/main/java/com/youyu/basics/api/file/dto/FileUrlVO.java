package com.youyu.basics.api.file.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 带有效期的文件访问地址。
 * <p>
 * 地址里带服务端签发的下载令牌，可直接用于 {@code <img src>}、{@code <a href>} 等
 * 无法附加请求头的场景；过期后重新申请即可。
 */
@Data
@Schema(description = "带有效期的文件访问地址")
public class FileUrlVO {

    /** 文件ID */
    @Schema(description = "文件ID")
    private String fileId;

    /** 访问地址（带令牌） */
    @Schema(description = "访问地址（带令牌）")
    private String url;

    /** 过期时间（秒级时间戳） */
    @Schema(description = "过期时间（秒级时间戳）")
    private Long expireAt;
}

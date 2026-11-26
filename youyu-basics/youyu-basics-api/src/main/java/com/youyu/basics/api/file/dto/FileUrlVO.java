package com.youyu.basics.api.file.dto;

import lombok.Data;

/**
 * 带有效期的文件访问地址。
 * <p>
 * 地址里带服务端签发的下载令牌，可直接用于 {@code <img src>}、{@code <a href>} 等
 * 无法附加请求头的场景；过期后重新申请即可。
 */
@Data
public class FileUrlVO {

    /** 文件ID */
    private String fileId;

    /** 访问地址（带令牌） */
    private String url;

    /** 过期时间（秒级时间戳） */
    private Long expireAt;
}

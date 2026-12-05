package com.youyu.basics.api.file.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 文件短链信息。
 */
@Data
@Schema(description = "文件短链信息")
public class ShortLinkVO {

    /** 短码 */
    @Schema(description = "短码")
    private String code;

    /** 对外短链地址（{@code {publicBaseUrl}/f/{code}}），可直接发给外部使用 */
    @Schema(description = "对外短链地址（{@code {publicBaseUrl}/f/{code}}），可直接发给外部使用")
    private String url;

    /** 失效时间戳（秒）；{@code null} 表示永久（只能主动撤销） */
    @Schema(description = "失效时间戳（秒）；{@code null} 表示永久（只能主动撤销）")
    private Long expireAt;
}

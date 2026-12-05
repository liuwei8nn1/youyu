package com.youyu.basics.api.file.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 创建文件短链请求。
 * <p>
 * 短链是「长期稳定链接」：{@code /f/{code}} 本身不携带签名、不会过期，
 * 访问时服务端才 302 到短期签名地址。因此它既满足长期使用，又能随时撤销。
 */
@Data
@Schema(description = "创建文件短链请求")
public class ShortLinkCreateRequest {

    /** 文件ID（字符串形式，避免 JS 精度丢失） */
    @Schema(description = "文件ID（字符串形式，避免 JS 精度丢失）")
    private String fileId;

    /**
     * 短链自身有效期（秒），可空。
     * <p>
     * <b>不传 = 永久</b>（推荐，短链的定位就是长期可用，靠撤销下线）。
     * 传了则从当前时间起算；超过服务端上限会直接报错。
     */
    @Schema(description = "短链自身有效期（秒），可空")
    private Long ttlSeconds;

    /** 备注（用途说明，便于日后定位哪些链接还在用） */
    @Schema(description = "备注")
    private String remark;
}

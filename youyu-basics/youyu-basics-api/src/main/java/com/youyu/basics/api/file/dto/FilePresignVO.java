package com.youyu.basics.api.file.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 上传预签名结果。
 * <p>
 * 客户端按返回的 {@code method / headers / uploadUrl} 原样发一次上传请求，
 * 再用 {@code token} 调确认接口；不感知背后是本地目录还是对象存储：
 * <ul>
 *   <li>{@code direct=true}：地址在第三方（S3 等），必须裸发，不能携带任何自定义头；</li>
 *   <li>{@code direct=false}：地址在自家网关，走正常请求封装（签名 + 登录态）。</li>
 * </ul>
 */
@Data
@Schema(description = "上传预签名结果")
public class FilePresignVO {

    /** 文件ID */
    @Schema(description = "文件ID")
    private String fileId;

    /**
     * 上传令牌：确认接口需要回传。
     * <p>
     * 只承载「服务端签发的 fileId」，不含任何槽位信息（目标路径、限制、归属、有效期都在
     * {@code yy_file} 的 PENDING 记录里）。这样 URL 不会随字段增加而膨胀，
     * 且授权判定以库为准，改库即刻生效。
     */
    @Schema(description = "上传令牌：确认接口需要回传")
    private String token;

    /** 上传地址（绝对 URL 或 /api/basics/... 相对路径） */
    @Schema(description = "上传地址（绝对 URL 或 /api/basics/... 相对路径）")
    private String uploadUrl;

    /** 上传动作（本地中转 POST / S3 预签名直传 PUT） */
    @Schema(description = "上传动作（本地中转 POST / S3 直传 PUT）")
    private String method;

    /** 必须使用的 Content-Type（由扩展名映射而来，客户端不得改写） */
    @Schema(description = "必须使用的 Content-Type（由扩展名映射而来，客户端不得改写）")
    private String contentType;

    /** 是否第三方直连地址 */
    @Schema(description = "是否第三方直连地址")
    private boolean direct;

    /** 上传令牌有效期（秒级时间戳） */
    @Schema(description = "上传令牌有效期（秒级时间戳）")
    private Long expireAt;
}

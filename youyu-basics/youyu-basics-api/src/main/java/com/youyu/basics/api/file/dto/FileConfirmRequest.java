package com.youyu.basics.api.file.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 上传确认请求。
 * <p>
 * 只回传 presign 拿到的令牌：令牌解出 fileId，槽位信息（目标路径、限制、归属、有效期）
 * 由服务端按 fileId 查 {@code yy_file} 的 PENDING 记录得到，不信任客户端声明的任何字段。
 */
@Data
@Schema(description = "上传确认请求")
public class FileConfirmRequest {

    /** presign 返回的上传令牌 */
    @Schema(description = "presign 返回的上传令牌")
    private String token;
}

package com.youyu.basics.api.file.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

import lombok.Data;

/**
 * 文件归属校验请求（内部接口用）。
 * <p>
 * <b>要解决的问题</b>：业务表里只存 fileId 时，「这个 fileId 是不是当前用户的」没有任何地方校验。
 * 攻击者用自己的合法登录态 + 合法签名，把自己的业务字段写成别人的 fileId，
 * 就能通过业务读接口持续拿到别人文件的访问地址 —— 签名机制挡不住，因为它只证明
 * 「请求是你发的」，不证明「这个 fileId 是你的」。
 * <p>
 * 因此业务侧在<b>写入</b> fileId 之前调用本接口，服务端返回「确实属于该用户」的那部分。
 */
@Data
@Schema(description = "文件归属校验请求（内部接口用）")
public class FileOwnershipRequest {

    /** 待校验的文件ID（字符串形式，避免雪花 Long 在 JSON 里丢精度） */
    @Schema(description = "待校验的文件ID（字符串形式，避免雪花 Long 在 JSON 里丢精度）")
    private List<String> fileIds;

    /**
     * 期望的归属用户ID。
     * <p>
     * <b>必填</b>：这里不允许为 null。{@code owner_user_id} 为空的文件是系统导出产物
     * （如用户列表报表），让它"无主可用"等于把报表公开 —— 传 null 会被直接拒绝。
     */
    @Schema(description = "期望的归属用户ID")
    private Long ownerUserId;
}

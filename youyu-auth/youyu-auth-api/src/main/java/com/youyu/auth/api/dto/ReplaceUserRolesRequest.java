package com.youyu.auth.api.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 幂等替换用户角色请求（内部服务调用）
 * <p>
 * 「替换」而非「追加」：传全量目标角色，auth 侧按差集做增删，
 * 避免调用方为了对齐状态先删后加导致权限瞬时清空。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReplaceUserRolesRequest {

    /** 用户身份ID（{@code yy_user_identity.id}） */
    private Long identityId;

    /** 目标角色ID列表；null 或空表示清空 */
    private List<Long> roleIds;
}

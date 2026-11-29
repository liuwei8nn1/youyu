package com.youyu.user.api.dto;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 用户摘要（供其他服务列表页批量回填用户名 / 昵称 / 头像）。
 * <p>
 * <b>只含最小字段</b>：内部接口不经过网关鉴权，绝不能把手机号、邮箱等敏感信息带出去。
 * <p>
 * {@link #id} 为身份ID（{@code yy_user_identity.id}，即登录上下文的 {@code sid}），
 * 与 {@code GET /internal/user/summaries} 的入参口径一致。
 */
@Data
public class UserSummaryVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 身份ID（yy_user_identity.id） */
    private Long id;

    private String username;

    private String nickname;

    /** 头像 fileId 或 builtin: 值，调用方按需换成访问地址 */
    private String avatar;

    private Integer gender;
}

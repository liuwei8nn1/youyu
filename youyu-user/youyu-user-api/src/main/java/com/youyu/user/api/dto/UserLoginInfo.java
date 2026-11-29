package com.youyu.user.api.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;

/**
 * 用户登录信息 DTO
 * 供 auth-service 调用时返回
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserLoginInfo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 用户身份ID（{@code yy_user_identity.id}）
     * <p>auth 服务据此定位登录凭证；业务用户ID由凭证侧带出
     */
    private Long identityId;

    /** 用户名 */
    private String username;

    /** 手机号 */
    private String phone;

    /** 邮箱 */
    private String email;

    /** 用户状态：0-禁用, 1-正常, 2-锁定 */
    private Integer status;

    /**
     * 所属商户ID
     * <p>0 表示平台员工（可见全平台数据）；正整数表示商户员工
     * （数据操作被限制在本商户内）；null 表示无商户归属
     */
    private Long merchantId;

    /**
     * 是否商户主账号
     * <p>主账号拥有所属商户的全部数据权限
     */
    private Boolean owner;

    /** 所属部门ID（仅员工） */
    private Long deptId;
}

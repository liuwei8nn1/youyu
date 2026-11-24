package com.youyu.user.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.youyu.framework.datasource.mybatis.BaseDO;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;

/**
 * 用户资料持久化对象
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("yy_user_profile")
public class UserProfileDO extends BaseDO {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long identityId; // 关联 yy_user_identity.id（Auth领域主键）
    private String username; // 用户名（用于登录）
    private String nickname;
    private String avatar;
    private String email; // 邮箱（可用于登录）
    private String phone; // 手机号（可用于登录）
    private Integer gender;
    private LocalDate birthday; // DATE 列，无时刻
    private String signature;

    public static final String IDENTITY_ID = "identity_id";
    public static final String USERNAME = "username";
    public static final String PHONE = "phone";
    public static final String EMAIL = "email";
}

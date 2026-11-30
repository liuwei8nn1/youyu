package com.youyu.auth.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 密码历史数据对象 - 对应 yy_password_history
 * <p>
 * 只存密文，用于「最近 N 次密码禁止复用」判定。
 */
@Data
@TableName("yy_password_history")
public class PasswordHistoryDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 关联 yy_user_identity.id */
    private Long identityId;

    /** 历史密码（BCrypt 密文） */
    private String password;

    /** 记录时间 */
    private LocalDateTime createTime;

    public static final String ID = "id";
    public static final String IDENTITY_ID = "identity_id";
    public static final String CREATE_TIME = "create_time";
}

package com.youyu.auth.infrastructure.persistence.entity;

import java.io.Serial;
import java.io.Serializable;

import com.baomidou.mybatisplus.annotation.TableName;
import com.youyu.common.context.UserType;
import com.youyu.framework.datasource.mybatis.LogicDeleteBaseDO;
import lombok.Data;

/**
 * 用户身份数据对象 - 对应 yy_user_identity 表
 * <p>
 * 逻辑删除：账号被删除后仍保留 {@code (user_id, user_type)} 与用户名，
 * 一是让 {@code yy_employee} 的软删档案不指向一条消失的凭证，二是保住
 * {@code create_by} / 登录日志 / 密码历史里那些 identityId 的可追溯性。
 * <p>
 * <b>这张表禁止写原生 SQL</b>：绕过 MyBatis-Plus 就没有 {@code delete_time = 0} 过滤，
 * 已删账号会被当成活的捞出来。需要特殊查询时走仓储 + 显式带上删除条件。
 */
@Data
@TableName("yy_user_identity")
public class UserIdentityDO extends LogicDeleteBaseDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;
    /** 业务用户ID（员工场景下等于 yy_employee.id） */
    private Long userId;
    /** 用户名 */
    private String username;
    /** 密码 */
    private String password;
    /** 用户类型 {@link UserType} */
    private Integer userType;
    /**
     * 所属商户ID：0-平台员工，正整数-商户员工，null-C 端顾客
     * <p>与 {@code yy_employee.merchant_id} 同源，建号时由 user 服务写入
     */
    private Long merchantId;
    /** 是否启用 */
    private Boolean enabled;

    /** 是否必须先修改密码（管理员创建 / 重置后为 true，本人改密后置 false） */
    private Boolean mustChangePassword;

    /** @see #userId */
    public static final String USER_ID = "user_id";
    /** @see #username */
    public static final String USERNAME = "username";
    /** @see #password */
    public static final String PASSWORD = "password";
    /** @see #userType */
    public static final String USER_TYPE = "user_type";
    /** @see #merchantId */
    public static final String MERCHANT_ID = "merchant_id";
    /** @see #enabled */
    public static final String ENABLED = "enabled";
    /** @see #mustChangePassword */
    public static final String MUST_CHANGE_PASSWORD = "must_change_password";

}

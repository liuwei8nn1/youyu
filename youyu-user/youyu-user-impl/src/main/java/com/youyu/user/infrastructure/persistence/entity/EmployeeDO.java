package com.youyu.user.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.*;
import com.youyu.framework.datasource.mybatis.*;
import lombok.*;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 员工资料数据对象
 * <p>平台员工与商户员工同表，用 merchantId 区分（0 = 平台员工）
 */
@Getter
@Setter
@TableName("yy_employee")
public class EmployeeDO extends LogicDeleteBaseDO implements MerchantScoped {

    @Serial
    private static final long serialVersionUID = 1L;


    /** 关联user_identity.id（Auth领域主键，用于授权） */
    private Long identityId;

    /** 所属商户ID（0 = 平台员工） */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long merchantId;

    /** 是否商户主账号 */
    private Boolean owner;

    /** 用户名 */
    private String username;

    /** 手机号 */
    private String phone;

    /** 邮箱 */
    private String email;

    /** 部门ID */
    private Long deptId;

    /** 岗位ID（引用 yy_sys_post.id） */
    private Long postId;

    /** 状态: 0-禁用, 1-启用 */
    private Integer status;

    /** 入职时间 */
    private LocalDateTime hireDate;

    public static final String ID = "id";
    public static final String IDENTITY_ID = "identity_id";
    public static final String USERNAME = "username";
    public static final String PHONE = "phone";
    public static final String EMAIL = "email";
    public static final String DEPT_ID = "dept_id";
    public static final String POST_ID = "post_id";
    public static final String STATUS = "status";
}

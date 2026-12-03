package com.youyu.auth.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.youyu.common.context.UserType;
import com.youyu.framework.datasource.mybatis.LogicDeleteBaseDO;
import com.youyu.framework.datasource.mybatis.MerchantScoped;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 角色数据对象
 * <p>
 * 角色按 {@code merchant_id} 归属租户，{@code 0} 表示平台。
 * {@code role_code} 在同一商户内唯一（{@code uk_merchant_role_code_delete_time}）。
 * <p>
 * <b>注意</b>：这里实现 {@link MerchantScoped} 只表达「有商户归属这一列」，
 * {@code RoleRepositoryImpl} <b>刻意不继承</b> {@code MerchantScopedRepositoryImpl} ——
 * 那个基类把 {@code merchant_id = 0} 当作「平台身份，不追加条件」，会让平台看到所有商户的角色。
 * 角色表的语义是「归属」而不是「被隔离的业务数据」，过滤条件必须显式写。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("yy_sys_role")
public class RoleDO extends LogicDeleteBaseDO implements MerchantScoped {

    private String roleCode;
    private String roleName;
    private String description;
    /**
     * 用户类型: 1-顾客, 2-员工
     * @see UserType
     */
    private Integer userType;
    /**
     * 所属商户ID: 0-平台
     */
    private Long merchantId;
    /**
     * 是否系统内置: 0-否, 1-是（内置角色禁删、禁改菜单）
     */
    private Integer builtin;
    /**
     * 数据权限: 1-全部, 2-本部门, 3-本部门及下级, 4-仅本人, 5-指定商户
     * <p>只落库不解析，商户数据边界由仓储层强制
     */
    private Integer dataScope;
    private Integer status;
    private Integer sortOrder;

    // ==================== 字段常量定义 ====================
    public static final String ROLE_CODE = "role_code";
    public static final String ROLE_NAME = "role_name";
    public static final String DESCRIPTION = "description";
    public static final String USER_TYPE = "user_type";
    public static final String MERCHANT_ID = "merchant_id";
    public static final String BUILTIN = "builtin";
    public static final String DATA_SCOPE = "data_scope";
    public static final String STATUS = "status";
    public static final String SORT_ORDER = "sort_order";
}

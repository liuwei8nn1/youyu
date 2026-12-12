package com.youyu.auth.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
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
 * <b>注意</b>：这里<b>没有</b>实现 {@link MerchantScoped}，租户插件因此不会给
 * {@code yy_sys_role} 追加条件。原因是角色不需要「商户越权隔离」：
 * 平台必须能看到并维护所有商户的角色（{@code merchant_id = 0} 才是它自己的内置角色），
 * 而租户插件对 {@code 0} 的口径是「不加条件看全量」，两者语义正好相反。
 * 因此角色表的过滤条件在 {@code RoleRepositoryImpl} 里显式写。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("yy_sys_role")
public class RoleDO extends LogicDeleteBaseDO {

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

    /**
     * 乐观锁版本号
     * <p>
     * 角色的「信息」和「菜单授权」共用这一个版本号：一次授权保存 = 一次角色行更新，
     * 两个人同时改同一个角色的菜单，后提交的一方会拿到 0 行更新而失败，不会互相覆盖。
     */
    @Version
    @TableField(fill = FieldFill.INSERT)
    private Integer version;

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
    public static final String VERSION = "version";
}

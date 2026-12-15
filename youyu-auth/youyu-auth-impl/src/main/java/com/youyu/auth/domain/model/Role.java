package com.youyu.auth.domain.model;

import com.youyu.common.exception.GenericErrorCode;
import com.youyu.auth.api.constant.AuthI18nKey;
import java.time.LocalDateTime;

import com.youyu.auth.domain.command.CreateRoleCmd;
import com.youyu.auth.domain.command.UpdateRoleCmd;
import com.youyu.common.context.UserType;
import com.youyu.common.enums.RoleScope;
import com.youyu.framework.datasource.mybatis.BaseDO;
import com.youyu.framework.datasource.mybatis.MerchantScoped;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;
import com.youyu.common.i18n.AssertBusiness;

/**
 * 角色聚合根
 * <p>
 * <b>角色是租户私有数据</b>：归属由 {@link #merchantId} 表达，
 * {@code 0} = 平台角色，正整数 = 该商户的角色。平台角色只能授给平台员工，
 * 商户角色只能授给本商户员工；不存在「通用角色」——商户想复用平台模板时复制一条自己的。
 * <p>
 * {@code roleCode} 在同一 {@code merchantId} 内唯一，不同商户可以各建一个 {@code STORE_MANAGER}。
 */
@Getter
@Setter
@Accessors(chain = true)
public class Role extends BaseDO {

    /** 角色编码（同商户内唯一） */
    private String roleCode;

    /** 角色名称 */
    private String roleName;

    /** 角色描述 */
    private String description;

    /**
     * 用户类型: 1-顾客, 2-员工
     * <p>
     * 与 {@link #merchantId} 正交：平台员工角色是 {@code (0, 2)}，商户员工角色是 {@code (N, 2)}，
     * C 端顾客角色只能是 {@code (0, 1)}。
     *
     * @see com.youyu.common.context.UserType
     */
    private Integer userType;

    /**
     * 所属商户ID：{@code 0} = 平台角色，正整数 = 该商户的角色
     *
     * @see MerchantScoped#PLATFORM_MERCHANT_ID
     */
    private Long merchantId;

    /**
     * 是否系统内置：{@code 1} 表示开通流程自动创建，禁止删除、禁止调整菜单权限
     * <p>
     * 只有商户主账号角色（{@code MERCHANT_OWNER}）会被标记，防止商户把自己的后台改到进不去。
     */
    private Integer builtin;

    /**
     * 数据权限（角色能看到多大范围的数据）
     * <p>
     * 目前只落库不参与解析：商户数据边界由仓储层的 {@code merchant_id} 强制，
     * 与角色配置无关。留字段是为了后续「商户内按部门隔离」。
     */
    private Integer dataScope;

    /** 状态: 0-禁用, 1-启用 */
    private Integer status;

    /** 排序号 */
    private Integer sortOrder;

    /**
     * 乐观锁版本号（角色信息与菜单授权共用一个）
     * <p>
     * 授权保存时把它当「栅栏」：版本对不上说明有人刚改过这个角色，直接拒绝，
     * 而不是把对方的菜单按自己这份全量列表覆盖掉。
     */
    private Integer version;

    /** 内置角色的默认数据权限：全部 */
    private static final Integer DEFAULT_DATA_SCOPE = 1;

    /**
     * 禁用角色
     */
    public void disable() {
        this.status = 0;
    }

    /**
     * 启用角色
     */
    public void enable() {
        this.status = 1;
    }

    /**
     * 是否系统内置角色
     */
    public boolean isBuiltin() {
        return Integer.valueOf(1).equals(this.builtin);
    }

    /**
     * 是否平台角色
     */
    public boolean isPlatformRole() {
        return merchantId != null && merchantId == MerchantScoped.PLATFORM_MERCHANT_ID;
    }

    /**
     * 创建角色（租户自助创建）
     *
     * @param cmd        创建参数
     * @param merchantId 所属商户ID，由应用层按调用者身份决定，不接受请求体指定
     */
    public static Role create(CreateRoleCmd cmd, Long merchantId) {
        return create(cmd, merchantId, 0);
    }

    /**
     * 创建角色（指定是否内置，仅供开通流程使用）
     *
     * @param cmd        创建参数
     * @param merchantId 所属商户ID
     * @param builtin    是否内置
     */
    public static Role create(CreateRoleCmd cmd, Long merchantId, int builtin) {
        Role role = new Role();
        role.roleCode = cmd.roleCode();
        role.roleName = cmd.roleName();
        role.description = cmd.description();
        role.userType = cmd.userType() != null ? cmd.userType() : UserType.STAFF.getValue();
        role.merchantId = merchantId == null ? MerchantScoped.PLATFORM_MERCHANT_ID : merchantId;
        role.builtin = builtin;
        role.dataScope = DEFAULT_DATA_SCOPE;
        role.status = 1;
        role.sortOrder = cmd.sortOrder() != null ? cmd.sortOrder() : 0;
        role.setCreateTime(LocalDateTime.now());
        role.setUpdateTime(LocalDateTime.now());
        return role;
    }

    /**
     * 更新角色信息
     * <p>
     * 编码、归属、内置标记创建后不可改：改编码等于换一个角色，改归属等于跨租户搬运。
     */
    public void updateInfo(UpdateRoleCmd cmd) {
        this.roleName = cmd.roleName();
        this.description = cmd.description();
        if (cmd.userType() != null) {
            this.userType = cmd.userType();
        }
        this.sortOrder = cmd.sortOrder();
    }

    /**
     * 验证角色是否可用
     */
    public void validateActive() {
        AssertBusiness.assertTrueWithCode(this.status != null && this.status == 1, GenericErrorCode.STATE_NOT_ALLOWED, AuthI18nKey.AUTH_ROLE_DISABLED);
    }

    /**
     * 角色归属与目标商户是否一致（越权判据）
     *
     * @param targetMerchantId 目标商户ID，{@code 0} 表示平台
     */
    public boolean belongsTo(Long targetMerchantId) {
        long target = targetMerchantId == null ? MerchantScoped.PLATFORM_MERCHANT_ID : targetMerchantId;
        return this.merchantId != null && this.merchantId == target;
    }

    /**
     * 该角色可授予的菜单作用域
     * <p>
     * 平台角色可授平台菜单与通用菜单，商户角色可授商户菜单与通用菜单。
     *
     * @return 菜单 {@code scope} 允许值
     */
    public java.util.List<Integer> assignableMenuScopes() {
        return isPlatformRole()
                ? RoleScope.platformAssignable()
                : RoleScope.merchantAssignable();
    }
}

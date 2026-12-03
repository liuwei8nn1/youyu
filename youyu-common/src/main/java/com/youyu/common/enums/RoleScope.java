package com.youyu.common.enums;

import lombok.Getter;

import java.util.List;

/**
 * 菜单归属作用域枚举
 * <p>
 * <b>只用于菜单</b>（{@code yy_sys_menu.scope}），表达「这个菜单能不能授给商户角色」。
 * 角色本身的归属由 {@code yy_sys_role.merchant_id} 表达，与本枚举无关。
 * <ul>
 *  <li>{@link #PLATFORM} 1: 仅平台。平台专属功能（用户/角色/菜单管理、商户管理、登录日志等）</li>
 *  <li>{@link #MERCHANT} 2: 平台与商户都可授。商户业务菜单（商品/交易/组织架构）与两边都要用的工具（下载中心、操作日志）</li>
 * </ul>
 * 只有两态：能不能给商户，是个布尔判断，不存在「全平台通用」这第三种归属。
 * <p>
 * 新增菜单默认 1（仅平台）；要开放给商户，必须显式标 2，并在 {@code yy_merchant_menu} 里勾给目标商户。
 */
@Getter
public enum RoleScope implements ValueEnum<RoleScope, Integer> {

    /**
     * 仅平台可授
     */
    PLATFORM(1, "仅平台"),

    /**
     * 平台与商户都可授
     */
    MERCHANT(2, "平台与商户");

    private final Integer value;
    private final String description;

    public static final RoleScope[] CACHE = values();

    RoleScope(Integer value, String description) {
        this.value = value;
        this.description = description;
    }

    @Override
    public String getLabel() {
        return description;
    }

    /**
     * 根据值获取枚举
     *
     * @param value 值
     * @return 枚举，未匹配时返回 null
     */
    public static RoleScope of(Integer value) {
        if (value == null) {
            return null;
        }
        return ValueEnum.of(RoleScope.class, value);
    }

    /**
     * 商户角色可授的菜单作用域：只有「平台与商户」这一档
     */
    public static List<Integer> merchantAssignable() {
        return List.of(MERCHANT.getValue());
    }

    /**
     * 平台角色可授的菜单作用域：两档都可以
     */
    public static List<Integer> platformAssignable() {
        return List.of(PLATFORM.getValue(), MERCHANT.getValue());
    }

    /**
     * 是否允许商户角色使用
     */
    public static boolean merchantVisible(Integer scope) {
        return MERCHANT.getValue().equals(scope);
    }
}

package com.youyu.common.enums;

import lombok.Getter;

import java.util.List;

/**
 * 角色作用域枚举
 * <ul>
 *  <li>{@link #PLATFORM}  1: 平台角色，只能由平台员工持有</li>
 *  <li>{@link #MERCHANT}  2: 商户角色，只能由某商户的员工持有</li>
 *  <li>{@link #COMMON}    3: 通用角色，两边都可用</li>
 * </ul>
 *
 * <p>与 {@code yy_sys_role.scope} 一一对应，用于角色分配时的越界校验。
 */
@Getter
public enum RoleScope implements ValueEnum<RoleScope, Integer> {

    /**
     * 平台角色
     */
    PLATFORM(1, "平台角色"),

    /**
     * 商户角色
     */
    MERCHANT(2, "商户角色"),

    /**
     * 通用角色
     */
    COMMON(3, "通用角色");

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
     * @return 角色作用域枚举，未匹配时返回 null
     */
    public static RoleScope of(Integer value) {
        if (value == null) {
            return null;
        }
        return ValueEnum.of(RoleScope.class, value);
    }

    /**
     * 商户员工可分配的作用域：商户角色 + 通用角色
     *
     * @return 作用域值列表
     */
    public static List<Integer> merchantAssignable() {
        return List.of(MERCHANT.getValue(), COMMON.getValue());
    }
}

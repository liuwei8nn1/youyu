package com.youyu.common.enums;

import lombok.Getter;

/**
 * 启用状态枚举
 * <ul>
 *  <li>{@link #DISABLED}  0: 禁用</li>
 *  <li>{@link #ENABLED}   1: 启用</li>
 * </ul>
 *
 * <p>用于员工状态、岗位状态、角色状态等 0/1 语义的字典。
 */
@Getter
public enum EnableStatus implements ValueEnum<EnableStatus, Integer> {

    /**
     * 禁用
     */
    DISABLED(0, "禁用"),

    /**
     * 启用
     */
    ENABLED(1, "启用");

    private final Integer value;
    private final String description;

    public static final EnableStatus[] CACHE = values();

    EnableStatus(Integer value, String description) {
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
     * @return 启用状态枚举，未匹配时返回 null
     */
    public static EnableStatus of(Integer value) {
        if (value == null) {
            return null;
        }
        return ValueEnum.of(EnableStatus.class, value);
    }

    /**
     * 是否启用
     *
     * @param value 值
     * @return true-启用
     */
    public static boolean isEnabled(Integer value) {
        return ENABLED.getValue().equals(value);
    }
}

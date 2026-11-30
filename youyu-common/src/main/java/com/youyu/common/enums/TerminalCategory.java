package com.youyu.common.enums;

import lombok.Getter;

/**
 * 终端大类
 * <ul>
 *  <li>{@link #WEB}   1: 网页（电脑网页 / 手机网页）</li>
 *  <li>{@link #APP}   2: 移动应用</li>
 *  <li>{@link #MINI}  3: 小程序</li>
 *  <li>{@link #OTHER} 9: 其他 / 未知</li>
 * </ul>
 * <p>
 * 与 {@link TerminalType#getCategory()} 形成两级：<b>大类用于筛选与统计，细类用于展示</b>。
 * 数据库只存细类（{@code yy_user_device.client_type}），大类由枚举推导，不冗余落库。
 */
@Getter
public enum TerminalCategory implements ValueEnum<TerminalCategory, Integer> {

    /** 网页 */
    WEB(1, "网页"),

    /** 移动应用 */
    APP(2, "App"),

    /** 小程序 */
    MINI(3, "小程序"),

    /** 其他 */
    OTHER(9, "其他");

    private final Integer value;
    private final String description;

    public static final TerminalCategory[] CACHE = values();

    TerminalCategory(Integer value, String description) {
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
     * @return 大类，未匹配时返回 null
     */
    public static TerminalCategory of(Integer value) {
        if (value == null) {
            return null;
        }
        return ValueEnum.of(TerminalCategory.class, value);
    }

    /**
     * 按名称查找（查询参数里传 {@code WEB} / {@code APP} 这种 code 时用）
     *
     * @param name 大类名称，忽略大小写与首尾空白
     * @return 大类，未匹配时返回 null
     */
    public static TerminalCategory ofName(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        String code = name.trim().toUpperCase(java.util.Locale.ROOT);
        for (TerminalCategory category : CACHE) {
            if (category.name().equals(code)) {
                return category;
            }
        }
        return null;
    }
}

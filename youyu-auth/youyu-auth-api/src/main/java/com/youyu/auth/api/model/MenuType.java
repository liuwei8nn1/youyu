package com.youyu.auth.api.model;

import com.youyu.auth.api.constant.AuthI18nKey;
import com.youyu.common.enums.ValueEnum;
import com.youyu.common.context.UserType;
import com.youyu.common.i18n.I18N;
import lombok.Getter;

/**
 * 菜单类型枚举
 * <ul>
 *  <li> {@link #DIRECTORY}  1: 目录
 *  <li> {@link #MENU}  2: 菜单
 *  <li> {@link #BUTTON}  3: 按钮
 * </ul>
 */
@Getter
public enum MenuType implements ValueEnum<MenuType, Integer> {
    
    /**
     * 目录
     */
    DIRECTORY(1, "目录"),
    
    /**
     * 菜单
     */
    MENU(2, "菜单"),
    
    /**
     * 按钮
     */
    BUTTON(3, "按钮");
    
    private final Integer value;
    private final String description;
    public final static MenuType[] CACHE = values();
    
    MenuType(Integer value, String description) {
        this.value = value;
        this.description = description;
    }

    @Override
    public String getLabel() {
        return description;
    }

    /**
     * 根据值获取枚举
     * @param value 值
     * @return 菜单类型枚举
     */
    public static MenuType of(Integer value) {
        if (value == null) {
            return null;
        }
        MenuType type = ValueEnum.of(MenuType.class, value);
        if (type == null) {
            throw new IllegalArgumentException(I18N.msg(AuthI18nKey.AUTH_MENU_TYPE_INVALID, value));
        }
        return type;
    }
}

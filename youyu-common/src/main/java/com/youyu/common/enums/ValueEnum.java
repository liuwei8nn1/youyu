package com.youyu.common.enums;

import java.io.Serializable;
import java.util.List;

import org.jspecify.annotations.Nullable;

/**
 * 值枚举接口
 * 用于支持基于值的枚举验证
 *
 * @param <E> 枚举类型
 * @param <V> 值类型
 */
public interface ValueEnum<E extends Enum<E>, V extends Serializable> {

    /**
     * 获取枚举的值
     *
     * @return 枚举值
     */
    V getValue();

    /**
     * 获取枚举常量缓存数组（枚举声明顺序）
     * <p>
     * 默认基于 {@link Class#getEnumConstants()}，如需自定义顺序/子集可覆盖此方法
     *
     * @return 枚举常量数组
     */
    @SuppressWarnings("unchecked")
    default ValueEnum<E, V>[] getCache() {
        return (ValueEnum<E, V>[]) getClass().getEnumConstants();
    }

    String getLabel();

    /**
     * 根据指定的枚举value值转换为对应的枚举实例
     * <p>
     * 首次调用时解析枚举 cache 并缓存到 {@link ClassValue}，若值为 Integer 且连续递增则走下标 O(1) 查找
     *
     * @param enumType 枚举类
     * @param value    枚举值
     * @param <E>      枚举类型
     * @param <V>      值类型
     * @return 匹配的枚举实例，未匹配时返回 null
     */
    static <E extends Enum<E> & ValueEnum<E, V>, V extends Serializable> E of(Class<E> enumType, V value) {
        return ValueEnumLookup.of(enumType, value);
    }

    default boolean eq(V val) {
        return getValue().equals(val);
    }

    static String label(@Nullable ValueEnum<?, ?> t) {
        return t == null ? null : t.getLabel();
    }

    static String name(@Nullable Enum<?> t) {
        return t == null ? null : t.name();
    }

    static <V extends Serializable> V value(@Nullable ValueEnum<?, V> t) {
        return value(t, null);
    }

    static <V extends Serializable> V value(@Nullable ValueEnum<?, V> t, V defaultValue) {
        return t == null ? defaultValue : t.getValue();
    }

    default boolean includeAll(List<V> values) {
        for (V val : values) {
            boolean found = false;
            for (ValueEnum<E, V> t : getCache()) {
                if (t.eq(val)) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                return false;
            }
        }
        return true;
    }

}

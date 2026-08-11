package com.youyu.common.enums;

import java.io.Serializable;

/**
 * 值枚举查找器
 * <p>
 * 按枚举类缓存解析结果，支持 Integer 连续递增值的下标 O(1) 查找
 *
 * @param <E> 枚举类型
 * @param <V> 值类型
 */
public final class ValueEnumLookup<E extends Enum<E> & ValueEnum<E, V>, V extends Serializable> {

    private static final ClassValue<ValueEnumLookup<?, ?>> CACHE = new ClassValue<>() {
        @Override
        protected ValueEnumLookup<?, ?> computeValue(Class<?> type) {
            return new ValueEnumLookup<>(type);
        }
    };

    private static final ValueEnum<?, ?>[] EMPTY_VALUES = new ValueEnum<?, ?>[0];

    /** 枚举常量缓存数组 */
    private final ValueEnum<E, V>[] values;
    /** 缓存数组长度 */
    private final int length;
    /** 递增起始值 */
    private final int start;
    /** 是否 Integer 且连续递增（可用下标查找） */
    private final boolean indexed;

    @SuppressWarnings("unchecked")
    private ValueEnumLookup(Class<?> enumType) {
        E[] constants = (E[]) enumType.getEnumConstants();
        if (constants == null || constants.length == 0) {
            values = (ValueEnum<E, V>[]) EMPTY_VALUES;
            length = 0;
            start = 0;
            indexed = false;
            return;
        }
        values = constants[0].getCache();
        length = values.length;
        int s = 0;
        boolean idx = true;
        for (int i = 0; i < length; i++) {
            V v = values[i].getValue();
            if (!(v instanceof Integer)) {
                idx = false;
                break;
            }
            int vi = (Integer) v;
            if (i == 0) {
                s = vi;
            } else if (vi != s + i) {
                idx = false;
                break;
            }
        }
        start = s;
        indexed = idx;
    }

    /**
     * 按枚举类获取查找器实例（配合枚举类静态持有，消除每次调用的缓存查询开销）
     *
     * @param enumType 枚举类
     * @param <E>      枚举类型
     * @param <V>      值类型
     * @return 查找器实例
     */
    public static <E extends Enum<E> & ValueEnum<E, V>, V extends Serializable> ValueEnumLookup<E, V> byClass(Class<E> enumType) {
        return lookup(enumType);
    }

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
    public static <E extends Enum<E> & ValueEnum<E, V>, V extends Serializable> E of(Class<E> enumType, V value) {
        if (enumType == null || value == null) {
            return null;
        }
        return lookup(enumType).of(value);
    }

    /**
     * 判断枚举是否包含指定值
     * <p>
     * 类型安全入口：要求枚举类已知（{@code Class<E>}），内部走与 {@link #of} 相同的查找路径（Integer 递增下标 O(1)）
     *
     * @param enumType 枚举类
     * @param value    枚举值
     * @param <E>      枚举类型
     * @param <V>      值类型
     * @return 包含返回 true，否则 false
     */
    public static <E extends Enum<E> & ValueEnum<E, V>, V extends Serializable> boolean contains(Class<E> enumType, V value) {
        if (enumType == null || value == null) {
            return false;
        }
        return lookup(enumType).of(value) != null;
    }

    /**
     * 查找匹配的枚举实例
     *
     * @param value 枚举值
     * @return 匹配的枚举实例，未匹配时返回 null
     */
    public E of(V value) {
        return find(value);
    }

    /**
     * 查找匹配的枚举实例
     *
     * @param value 枚举值
     * @return 匹配的枚举实例，未匹配时返回 null
     */
    @SuppressWarnings("unchecked")
    E find(V value) {
        if (indexed) {
            if (value instanceof Integer) {
                int i = (Integer) value - start;
                if (i >= 0 && i < length) {
                    return (E) values[i];
                }
            }
            return null;
        }
        for (ValueEnum<E, V> t : values) {
            if (value.equals(t.getValue())) {
                return (E) t;
            }
        }
        return null;
    }

    /**
     * 按枚举类获取查找器实例（{@link ClassValue} 泛型擦除的唯一集中点）
     */
    @SuppressWarnings("unchecked")
    private static <E extends Enum<E> & ValueEnum<E, V>, V extends Serializable> ValueEnumLookup<E, V> lookup(Class<E> enumType) {
        return (ValueEnumLookup<E, V>) CACHE.get(enumType);
    }
}

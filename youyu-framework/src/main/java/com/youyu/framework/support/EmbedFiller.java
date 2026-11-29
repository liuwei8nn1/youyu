package com.youyu.framework.support;

import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * 列表关联字段批量填充工具。
 * <p>
 * 目的只有一个：<b>从 API 层面杜绝 N+1 查询</b>。先收集主键去重，再<b>一次</b>批量加载，
 * 最后遍历回填，调用方无法写出「循环里逐个查」的代码。
 * <p>
 * 用法（部门名回填）：
 * <pre>{@code
 * EmbedFiller.fill(rows, EmployeeVO::getDeptId,
 *         deptService::summaries,        // Collection<Long> -> Map<Long, DeptSummary>
 *         EmployeeVO::setDept);
 * }</pre>
 * 需要回填多个字段就调用多次，每次都是一次批量查询，不会退化为 N+1。
 * <p>
 * 不做缓存决策：缓存应该放在 {@code batchLoader} 内部（如 Redis / Caffeine），
 * 本类只负责「批量取 + 回填」。
 */
public final class EmbedFiller {

    private EmbedFiller() {
    }

    /**
     * 批量回填列表的关联字段。
     *
     * @param rows        待回填列表，可为 null / 空（直接返回）
     * @param idGetter    从元素取关联主键，返回 null 的元素会被跳过但仍以 null 回填
     * @param batchLoader 批量加载器：入参为去重后的非空主键集合，返回「主键 -> 值」映射
     * @param setter      回填动作；加载不到对应值时 value 为 null
     */
    public static <T, K, V> void fill(@Nullable Collection<T> rows,
                                      Function<? super T, @Nullable K> idGetter,
                                      Function<Collection<K>, Map<K, V>> batchLoader,
                                      BiConsumer<T, @Nullable V> setter) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        Set<K> ids = new LinkedHashSet<>();
        for (T row : rows) {
            if (row == null) {
                continue;
            }
            K id = idGetter.apply(row);
            if (id != null) {
                ids.add(id);
            }
        }
        if (ids.isEmpty()) {
            return;
        }
        Map<K, V> loaded = batchLoader.apply(ids);
        for (T row : rows) {
            if (row == null) {
                continue;
            }
            K id = idGetter.apply(row);
            setter.accept(row, id == null || loaded == null ? null : loaded.get(id));
        }
    }

    /**
     * 单对象回填（详情页），空对象直接返回。
     */
    public static <T, K, V> void fillOne(@Nullable T row,
                                         Function<? super T, @Nullable K> idGetter,
                                         Function<Collection<K>, Map<K, V>> batchLoader,
                                         BiConsumer<T, @Nullable V> setter) {
        if (row == null) {
            return;
        }
        fill(List.of(row), idGetter, batchLoader, setter);
    }
}

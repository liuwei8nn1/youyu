package com.youyu.framework.web.util;

import com.youyu.framework.datasource.mybatis.Page;

import java.util.function.Function;

/**
 * 分页结果类型转换工具
 *
 * <p>统一以 {@link Page} 作为出入参：{@code Page} 继承 MyBatis-Plus 的分页对象，
 * 但序列化时只输出 {@code list}（{@code records} 被 {@code @JsonIgnore}），
 * 直接返回 {@code com.baomidou...Page} 会让前端拿不到数据。</p>
 *
 * <p>转换走 {@link Page#transform(Function)}，在原有 list 上原地替换元素，
 * 不新开列表、不新建 Page 对象。</p>
 *
 * @author youyu
 * @since 2026-05-07
 */
public class PageUtil {

    /**
     * 将 {@code Page<Source>} 转换为 {@code Page<Target>}
     *
     * @param sourcePage 源分页对象
     * @param converter  元素转换函数
     * @param <Source>   源类型（如 DO）
     * @param <Target>   目标类型（如 Domain / VO）
     * @return 转换后的分页对象（与入参是同一个实例）
     */
    public static <Source, Target> Page<Target> convert(Page<Source> sourcePage,
                                                        Function<? super Source, ? extends Target> converter) {
        return sourcePage == null ? null : sourcePage.transform(converter);
    }
}

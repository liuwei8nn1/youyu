package com.youyu.framework.datasource.mybatis;

import java.util.function.Supplier;

import com.baomidou.mybatisplus.core.plugins.IgnoreStrategy;
import com.baomidou.mybatisplus.core.plugins.InterceptorIgnoreHelper;

/**
 * 单条语句的商户边界豁免
 * <p>
 * 语义只有一句：<b>被包住的那条 SQL 不加 {@code merchant_id} 条件；UPDATE 也不按上下文改写 SET 里的归属列</b>。
 * 供确实跨商户的读写使用——顾客按主键/业务键取回自己的数据、C 端公开列表、按消息体里的商户号做受控查询、
 * 以及商户员工上下文里对某条语句按显式 key 做无边界查询（如秒杀幂等判定）。
 * <p>
 * <b>和 {@code MerchantContextHolder#runWithoutTenantScope} 的区别</b>：
 * <ul>
 *   <li>本类只影响一条语句，<b>可以在商户作用域内使用</b>，不会放大后续语句；</li>
 *   <li>上下文声明覆盖整段代码（多条 SQL、远程调用、发 MQ），在商户作用域内使用会直接抛异常；</li>
 *   <li>本类不改 INSERT 的归属：插入必须回答「这条数据归谁」，仍由 {@code MybatisPlusMetaObjectHandler}
 *       按上下文写入。</li>
 * </ul>
 * <b>UPDATE 的 SET 为什么也要跳过</b>：WHERE 已经不加边界了，SET 再按「当前商户」强写归属，
 * 就会在跨商户更新时把别家的行过户到当前商户名下（例如商户上下文里改平台默认配置行 / 支付回调按 id 改单）。
 * 豁免内的 UPDATE 不再自动填充 {@code merchantId}：实体没带就不写（保持原归属），显式带了就写显式值。
 * <p>
 * 实现走 {@link InterceptorIgnoreHelper} 的线程级开关：{@code @InterceptorIgnore} 注解按 mapper
 * 方法生效，{@code selectById} 这类公共方法没法按调用点区分。作用域内执行的所有 SQL 都不加条件，
 * 所以这里约定<b>只包单条语句</b>，不要嵌套包一大段业务逻辑。
 *
 * @author LiuWei
 * @since 2026/12/12
 */
public final class MerchantScopeIgnore {

    /** 忽略租户条件（线程级） */
    private static final IgnoreStrategy IGNORE_TENANT_LINE = IgnoreStrategy.builder().tenantLine(true).build();

    /** 当前线程处于豁免中的嵌套计数（供自动填充判断 UPDATE 不覆盖归属） */
    private static final ThreadLocal<Integer> IGNORE_DEPTH = new ThreadLocal<>();

    private MerchantScopeIgnore() {
    }

    /**
     * 在「不加商户条件、UPDATE 不改写 SET 归属」的前提下执行一次查询/更新
     *
     * @param action 待执行的单条语句
     * @return 语句结果
     */
    public static <R> R call(final Supplier<R> action) {
        final Integer outer = IGNORE_DEPTH.get();
        IGNORE_DEPTH.set(outer == null ? 1 : outer + 1);
        try {
            return InterceptorIgnoreHelper.execute(IGNORE_TENANT_LINE, action);
        } finally {
            if (outer == null) {
                IGNORE_DEPTH.remove();
            } else {
                IGNORE_DEPTH.set(outer);
            }
        }
    }

    /**
     * 当前线程是否处于本类声明的豁免内（仅供同包的自动填充判断 UPDATE 的 SET 是否跳过归属覆盖）
     */
    static boolean isIgnoring() {
        final Integer depth = IGNORE_DEPTH.get();
        return depth != null && depth > 0;
    }
}

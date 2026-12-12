package com.youyu.framework.datasource.mybatis;

import java.util.function.Supplier;

import com.baomidou.mybatisplus.core.plugins.IgnoreStrategy;
import com.baomidou.mybatisplus.core.plugins.InterceptorIgnoreHelper;

/**
 * 单条语句的商户边界豁免
 * <p>
 * 语义只有一句：<b>被包住的那条 SQL 不加 {@code merchant_id} 条件</b>。供确实跨商户的读写使用——
 * 顾客按主键/业务键取回自己的数据、C 端公开列表、按消息体里的商户号做受控查询、
 * 以及商户员工上下文里对某条语句按显式 key 做无边界查询（如秒杀幂等判定）。
 * <p>
 * <b>和 {@code MerchantContextHolder#runWithoutTenantScope} 的区别</b>：
 * <ul>
 *   <li>本类只影响一条语句，<b>可以在商户作用域内使用</b>，不会放大后续语句；</li>
 *   <li>上下文声明覆盖整段代码（多条 SQL、远程调用、发 MQ），在商户作用域内使用会直接抛异常；</li>
 *   <li>本类不影响 {@code MybatisPlusMetaObjectHandler} 的写入归属纠正——只改 SQL 条件。</li>
 * </ul>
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

    private MerchantScopeIgnore() {
    }

    /**
     * 在「不加商户条件」的前提下执行一次查询/更新
     *
     * @param action 待执行的单条语句
     * @return 语句结果
     */
    public static <R> R call(final Supplier<R> action) {
        return InterceptorIgnoreHelper.execute(IGNORE_TENANT_LINE, action);
    }
}

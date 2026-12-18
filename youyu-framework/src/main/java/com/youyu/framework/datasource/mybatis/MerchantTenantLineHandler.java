package com.youyu.framework.datasource.mybatis;

import java.util.List;

import com.baomidou.mybatisplus.core.metadata.TableInfo;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import com.youyu.framework.context.MerchantContextHolder;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import net.sf.jsqlparser.schema.Column;

/**
 * 商户行级隔离的租户处理器（MyBatis-Plus {@code TenantLineInnerInterceptor} 的租户口径）
 * <p>
 * <b>谁被隔离</b>：实体实现了 {@link MerchantScoped} 的表。判断走 {@link TableInfoHelper}，
 * 新增实体只要实现标记接口就自动纳入，不需要维护表名清单。
 * <p>
 * <b>三种情况</b>：
 * <ul>
 *   <li>显式跨商户（{@code runWithoutTenantScope}）：不加条件，看全部商户的数据；</li>
 *   <li>有商户归属（{@code >=0}）：追加 {@code merchant_id = 当前商户}。
 *       {@code 0} 是<b>平台自营这个商户</b>（{@code yy_merchant} 里 id=0 的行，
 *       有自己的部门、岗位、员工，也能上自己的商品），不是「超级权限」；</li>
 *   <li>没有商户归属（{@code null}）：<b>抛异常</b>。</li>
 * </ul>
 * 第二种是刻意 fail closed：租户表的每条 SQL 都必须能回答「代表谁」，答不出来就说明有入口漏了
 * {@code runAsMerchant} / {@code runWithoutTenantScope} / {@link MerchantScopeIgnore#call}。
 * 静默放行等于让漏加上下文的路径获得全表可见性，而且没有任何痕迹 —— 那是更坏的结果。
 * <p>
 * <b>跨商户可见（看全部商户的数据）必须显式声明</b>，且不在这里判断：总台按商户查业务数据用
 * {@code runAsMerchant}（商户号走接口入参），系统级跨商户总览用
 * {@code runWithoutTenantScope}，单条语句（如 C 端公开列表）用 {@link MerchantScopeIgnore#call}。
 * 让 {@code 0} 同时表示「平台自营」和「看全量」会让任何拿到 0 的路径静默获得全租户可见性。
 * <p>
 * <b>为什么不做 insert 补列</b>：写入归属由 {@code MybatisPlusMetaObjectHandler} 在实体层纠正
 * （商户员工强制覆盖、平台保留显式值；{@code MerchantScopeIgnore} 豁免的 UPDATE 不改写归属）。让插件补列只会「列里没有就补一个」，
 * 实体已经带了伪造值时它直接跳过，正好放过伪造。
 *
 * @author LiuWei
 * @since 2026/12/12
 */
public class MerchantTenantLineHandler implements TenantLineHandler {

    @Override
    public String getTenantIdColumn() {
        return MerchantScoped.MERCHANT_ID;
    }

    /**
     * 只有在 {@link #ignoreTable(String)} 返回 {@code false} 时才会被调用，
     * 此时当前线程一定有商户号（{@code >=0}，其中 0 = 平台自营）。
     */
    @Override
    public Expression getTenantId() {
        final Long merchantId = MerchantContextHolder.currentMerchantId();
        if (merchantId == null) {
            throw new IllegalStateException(
                    "租户条件需要商户号，但当前线程没有商户归属；这是 ignoreTable 与 getTenantId 的口径不一致，属于框架 bug");
        }
        return new LongValue(merchantId);
    }

    @Override
    public boolean ignoreTable(String tableName) {
        final TableInfo tableInfo = TableInfoHelper.getTableInfo(tableName);
        if (tableInfo == null || !MerchantScoped.class.isAssignableFrom(tableInfo.getEntityType())) {
            // 非租户表：不隔离
            return true;
        }
        if (MerchantContextHolder.isCrossMerchant()) {
            // 显式声明的跨商户视角（runWithoutTenantScope）：不加条件
            return true;
        }
        final Long merchantId = MerchantContextHolder.currentMerchantId();
        if (merchantId == null) {
            throw new IllegalStateException(
                    "没有商户归属的线程访问了租户表 " + tableName + "。"
                            + "异步入口（MQ 消费、定时任务、虚拟线程）请用 MerchantContextHolder.runAsMerchant(merchantId, ...) "
                            + "声明代表哪个商户执行；确需跨商户（看全部商户）的用 runWithoutTenantScope(...)；"
                            + "单条语句的跨商户查询（如 C 端公开列表）请用 MerchantScopeIgnore.call(...)。");
        }
        // 0 是平台自营这个商户，和 >0 一样要加条件；「看全部商户」只能由上面几种显式声明提供
        return false;
    }

    /**
     * 恒为 true：关闭插入时的租户列补全，写入归属由 {@code MybatisPlusMetaObjectHandler} 负责。
     */
    @Override
    public boolean ignoreInsert(List<Column> columns, String tenantIdColumn) {
        return true;
    }
}

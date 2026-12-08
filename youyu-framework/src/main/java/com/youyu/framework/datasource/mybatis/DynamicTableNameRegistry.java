package com.youyu.framework.datasource.mybatis;

import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.DynamicTableNameInnerInterceptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * 动态表名注册表（配合 MyBatis-Plus 的 {@code DynamicTableNameInnerInterceptor} 使用）
 * <p>
 * 框架内置表（MQ 补偿表 / 死信表）的表名允许通过配置自定义（如 {@code youyu.mq.compensation.table-name}），
 * 但 MyBatis-Plus 的表名写在 DO 的 {@code @TableName} 注解上（编译期固定）。
 * 本注册表保存「默认表名 → 实际表名」的映射，由拦截器在 SQL prepare 阶段查表替换：
 * <ul>
 *   <li>DO 注解上写<b>默认表名</b>；配置与默认值相同时无需注册（identity）。</li>
 *   <li>查不到映射的表名原样返回，业务表不受影响。</li>
 * </ul>
 * <p>
 * <b>惰性安装</b>：动态表名拦截器是全局的，全应用每条 SQL 都会多一次轻量解析成本，
 * 而本能力实际只服务少数几张框架表。因此拦截器不在数据层自动配置里无条件注册，
 * 而是由本类在所有单例初始化完成后（{@link SmartInitializingSingleton} 回调，早于任何业务 SQL）
 * 检查确有映射时才 {@code addInnerInterceptor}——没配置自定义表名的服务完全不装。
 * 表名会直接拼进 SQL，注册时做白名单校验（只允许字母、数字与下划线），
 * 配置写错时启动即失败，而不是把非法字符串带进 SQL。
 */
public class DynamicTableNameRegistry implements SmartInitializingSingleton {

    /** 表名会直接拼接进 SQL，只允许合法标识符字符 */
    private static final Pattern TABLE_NAME_PATTERN = Pattern.compile("[A-Za-z0-9_]+");

    /** 默认表名 → 实际表名；identity 映射不存，resolve 时回退原值 */
    private final Map<String, String> replacements = new ConcurrentHashMap<>();

    /** 惰性取全局拦截器；注册动作发生在各自动配置创建仓储 Bean 的阶段，此时按 Bean 类型惰性解析 */
    private final ObjectProvider<MybatisPlusInterceptor> interceptorProvider;

    /** 所有单例初始化是否已结束（结束后的注册走立即安装路径） */
    private volatile boolean singletonPhaseEnded = false;

    /** 拦截器是否已安装（幂等） */
    private boolean installed = false;

    public DynamicTableNameRegistry(ObjectProvider<MybatisPlusInterceptor> interceptorProvider) {
        this.interceptorProvider = interceptorProvider;
    }

    /**
     * 注册一条表名替换映射
     *
     * @param defaultTableName DO {@code @TableName} 上的默认表名
     * @param actualTableName  配置的实际表名；与默认表名相同时不注册（identity）
     * @throws IllegalArgumentException 表名为空或含非法字符（会直接拼接进 SQL）
     */
    public void register(String defaultTableName, String actualTableName) {
        validate(defaultTableName, "默认表名");
        validate(actualTableName, "配置表名");
        if (actualTableName.equals(defaultTableName)) {
            return;
        }
        replacements.put(defaultTableName, actualTableName);
        if (singletonPhaseEnded) {
            installIfNeeded();
        }
    }

    /** 供 {@code TableNameHandler} 调用：查映射，查不到原样返回 */
    public String resolve(String tableName) {
        return replacements.getOrDefault(tableName, tableName);
    }

    /**
     * 所有单例初始化完成后回调（早于任何业务 SQL）：
     * 确有映射才安装拦截器，没有映射的应用不付出任何解析成本
     */
    @Override
    public void afterSingletonsInstantiated() {
        singletonPhaseEnded = true;
        installIfNeeded();
    }

    private synchronized void installIfNeeded() {
        if (installed || replacements.isEmpty()) {
            return;
        }
        MybatisPlusInterceptor interceptor = interceptorProvider.getIfAvailable();
        if (interceptor == null) {
            throw new IllegalStateException(
                "已注册动态表名映射但未找到 MybatisPlusInterceptor，动态表名拦截器无法安装，"
                    + "请确认 MyBatis-Plus 数据层自动配置已启用");
        }
        interceptor.addInnerInterceptor(new DynamicTableNameInnerInterceptor((sql, tableName) -> resolve(tableName)));
        installed = true;
    }

    private void validate(String tableName, String purpose) {
        if (tableName == null || !TABLE_NAME_PATTERN.matcher(tableName).matches()) {
            throw new IllegalArgumentException(
                "非法的" + purpose + "：" + tableName + "，只允许字母、数字与下划线（它会直接拼接进 SQL）");
        }
    }
}

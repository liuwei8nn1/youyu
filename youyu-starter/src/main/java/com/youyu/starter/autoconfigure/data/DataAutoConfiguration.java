package com.youyu.starter.autoconfigure.data;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.baomidou.mybatisplus.autoconfigure.ConfigurationCustomizer;
import com.youyu.framework.datasource.mybatis.BooleanSmallintTypeHandler;
import com.youyu.framework.datasource.mybatis.DynamicTableNameRegistry;
import com.youyu.framework.datasource.mybatis.MerchantTenantLineHandler;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

/**
 * 数据层自动配置
 * <p>
 * 职责：
 * 1. MyBatis Plus 元数据处理器
 * 2. MyBatis Plus 分页插件
 * 3. 乐观锁插件（只对带 {@code @Version} 的实体生效）
 * 4. 动态表名注册表（框架内置表支持自定义表名，如 youyu.mq.compensation.table-name；
 *    动态表名拦截器由注册表在确有映射时惰性安装，没配置自定义表名的服务不注册）
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnClass(name = "com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor")
@Import({
		com.youyu.framework.datasource.mybatis.MybatisPlusMetaObjectHandler.class
})
public class DataAutoConfiguration {

	/**
	 * 动态表名映射注册表
	 * <p>
	 * 框架能力（如 MQ 补偿 / 死信）的自动配置把自己的「默认表名 → 配置表名」映射注册进来；
	 * 注册表在所有单例初始化完成后检查确有映射，才把 {@code DynamicTableNameInnerInterceptor}
	 * 安装到全局拦截器（惰性注册，见 {@link DynamicTableNameRegistry}）。
	 */
	@Bean
	public DynamicTableNameRegistry dynamicTableNameRegistry(
			ObjectProvider<MybatisPlusInterceptor> interceptorProvider) {
		return new DynamicTableNameRegistry(interceptorProvider);
	}

	/**
	 * Boolean ↔ SMALLINT(0/1) 类型映射（PG 不会像 MySQL 那样把 boolean 隐式转成 smallint）
	 */
	@Bean
	public ConfigurationCustomizer booleanSmallintTypeHandlerCustomizer() {
		return configuration -> configuration.getTypeHandlerRegistry()
				.register(Boolean.class, new BooleanSmallintTypeHandler());
	}

	/**
	 * 配置 MyBatis-Plus 拦截器链
	 * <p>
	 * <b>顺序不能乱</b>：租户插件必须在分页插件之前。分页会在库里再发一次 count 查询，
	 * 只有先追加了 {@code merchant_id} 条件，count 才不会跨商户统计。
	 * <p>
	 * 注意：分页插件必须配置，否则分页查询不会执行 count 语句，
	 * 导致 Page.getTotal() 返回 0
	 */
	@Bean
	public MybatisPlusInterceptor mybatisPlusInterceptor() {
		MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();

		// 商户行级隔离：只对实现了 MerchantScoped 的表追加 merchant_id 条件
		interceptor.addInnerInterceptor(new TenantLineInnerInterceptor(new MerchantTenantLineHandler()));

		// 分页插件，指定数据库类型为 PostgreSQL
		PaginationInnerInterceptor paginationInterceptor = new PaginationInnerInterceptor(DbType.POSTGRE_SQL);

		// 设置最大单页限制数量，默认 500 条，-1 不受限制
		paginationInterceptor.setMaxLimit(500L);

		// 溢出总页数后是否进行处理（默认不处理）
		paginationInterceptor.setOverflow(false);

		interceptor.addInnerInterceptor(paginationInterceptor);

		// 乐观锁：只对带 @Version 的实体生效（updateById / update(entity, wrapper) 会追加
		// version 条件并自增）。手写 @Update 与 update(null, wrapper) 不受影响，
		// 因此「版本号防人 vs 人」和「条件更新防状态机并发」可以共存。
		// 顺序在分页之后：官方要求的顺序是 租户 → 分页 → 乐观锁。
		interceptor.addInnerInterceptor(new OptimisticLockerInnerInterceptor());

		return interceptor;
	}
}

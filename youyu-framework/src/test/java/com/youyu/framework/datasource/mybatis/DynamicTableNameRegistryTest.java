package com.youyu.framework.datasource.mybatis;

import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.DynamicTableNameInnerInterceptor;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * DynamicTableNameRegistry 单元测试
 * <p>
 * 表名会直接拼接进 SQL（由动态表名拦截器替换），配置写错必须在注册阶段就失败；
 * 拦截器为惰性安装——确有映射时才挂到全局拦截器链上。
 */
class DynamicTableNameRegistryTest {

	/** provider 返回 null：只测注册/解析，不触发安装路径 */
	private DynamicTableNameRegistry newRegistryWithoutInterceptor() {
		@SuppressWarnings("unchecked")
		ObjectProvider<MybatisPlusInterceptor> provider = mock(ObjectProvider.class);
		when(provider.getIfAvailable()).thenReturn(null);
		return new DynamicTableNameRegistry(provider);
	}

	/** 场景：未注册映射的表名必须原样返回，业务表不受影响 */
	@Test
	void resolve_unregisteredTable_shouldReturnAsIs() {
		assertEquals("yy_order", newRegistryWithoutInterceptor().resolve("yy_order"));
	}

	/** 场景：注册替换映射后，默认表名被替换为实际表名 */
	@Test
	void resolve_registeredTable_shouldReturnReplacement() {
		DynamicTableNameRegistry registry = newRegistryWithoutInterceptor();
		registry.register("yy_mq_dead_letter", "mq_dead_letter_2");

		assertEquals("mq_dead_letter_2", registry.resolve("yy_mq_dead_letter"));
		assertEquals("yy_order", registry.resolve("yy_order"));
	}

	/** 场景：配置表名与默认表名相同（即没自定义）→ identity，无需映射 */
	@Test
	void register_sameName_shouldWorkAsIdentity() {
		DynamicTableNameRegistry registry = newRegistryWithoutInterceptor();
		registry.register("yy_mq_dead_letter", "yy_mq_dead_letter");

		assertEquals("yy_mq_dead_letter", registry.resolve("yy_mq_dead_letter"));
	}

	/** 场景：表名会直接拼进 SQL，非法字符必须在注册阶段就失败 */
	@Test
	void register_illegalTableName_shouldFailFast() {
		DynamicTableNameRegistry registry = newRegistryWithoutInterceptor();
		for (String tableName : List.of("", "mq order", "t; DROP TABLE user", "补偿表", "a-b", "`t`")) {
			IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
					() -> registry.register("yy_mq_dead_letter", tableName),
					"表名应被拒绝: " + tableName);
			assertTrue(ex.getMessage().contains(tableName), "异常信息应包含非法表名，便于定位配置项");
		}
	}

	/** 场景：null 表名（配置漏写且默认值被显式置空）同样拒绝 */
	@Test
	void register_nullTableName_shouldFailFast() {
		DynamicTableNameRegistry registry = newRegistryWithoutInterceptor();

		assertThrows(IllegalArgumentException.class,
				() -> registry.register("yy_mq_dead_letter", null));
	}

	// ==================== 惰性安装 ====================

	/** 场景：启动期注册了映射 → 单例初始化结束时把动态表名拦截器挂到全局拦截器链 */
	@Test
	void afterSingletonsInstantiated_withMapping_shouldInstallInterceptor() {
		MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
		@SuppressWarnings("unchecked")
		ObjectProvider<MybatisPlusInterceptor> provider = mock(ObjectProvider.class);
		when(provider.getIfAvailable()).thenReturn(interceptor);
		DynamicTableNameRegistry registry = new DynamicTableNameRegistry(provider);

		registry.register("yy_mq_dead_letter", "mq_dead_letter_2");
		registry.afterSingletonsInstantiated();

		assertEquals(1, interceptor.getInterceptors().size());
		assertInstanceOf(DynamicTableNameInnerInterceptor.class, interceptor.getInterceptors().getFirst());
	}

	/** 场景：没有任何映射（未配置自定义表名，绝大多数服务）→ 不安装拦截器，零解析成本 */
	@Test
	void afterSingletonsInstantiated_withoutMapping_shouldSkipInstall() {
		MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
		@SuppressWarnings("unchecked")
		ObjectProvider<MybatisPlusInterceptor> provider = mock(ObjectProvider.class);
		when(provider.getIfAvailable()).thenReturn(interceptor);
		DynamicTableNameRegistry registry = new DynamicTableNameRegistry(provider);

		registry.register("yy_mq_dead_letter", "yy_mq_dead_letter"); // identity，不产生映射
		registry.afterSingletonsInstantiated();

		assertEquals(0, interceptor.getInterceptors().size());
	}

	/** 场景：有映射但拿不到全局拦截器 → 启动即失败，而不是静默丢掉表名替换 */
	@Test
	void afterSingletonsInstantiated_interceptorMissing_shouldFailFast() {
		DynamicTableNameRegistry registry = newRegistryWithoutInterceptor();
		registry.register("yy_mq_dead_letter", "mq_dead_letter_2");

		IllegalStateException ex = assertThrows(IllegalStateException.class,
				registry::afterSingletonsInstantiated);
		assertTrue(ex.getMessage().contains("MybatisPlusInterceptor"));
	}

	/** 场景：安装幂等——多条映射 / 单例阶段结束后的新注册，都只挂一个拦截器，且新映射即时生效 */
	@Test
	void install_shouldBeIdempotentAndResolveLateMappings() {
		MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
		@SuppressWarnings("unchecked")
		ObjectProvider<MybatisPlusInterceptor> provider = mock(ObjectProvider.class);
		when(provider.getIfAvailable()).thenReturn(interceptor);
		DynamicTableNameRegistry registry = new DynamicTableNameRegistry(provider);

		registry.register("yy_mq_dead_letter", "mq_dead_letter_2");
		registry.register("yy_mq_message_compensation", "mq_compensation_2");
		registry.afterSingletonsInstantiated();
		// 单例阶段结束后（极端场景）补注册：不重复安装，映射即时生效
		registry.register("yy_other", "other_2");

		assertEquals(1, interceptor.getInterceptors().size());
		assertEquals("other_2", registry.resolve("yy_other"));
	}
}

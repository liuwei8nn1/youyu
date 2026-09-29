package com.youyu.auth.interfaces.controller.internal;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.youyu.auth.api.client.AuthFeignClient;
import com.youyu.auth.api.model.Permission;
import org.junit.Assert;
import org.junit.Test;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * 权限判定回源端点的不变量守卫。
 * <p>
 * {@code AuthServiceClient} 判定业务权限码时会 Feign 回源本服务的 internal 端点。
 * 这条链路上有两个一旦被破坏就会导致服务不可用或越权的硬约束：
 * <ol>
 *   <li><b>回源端点必须零 {@code @Permission}</b>。它一旦带上 {@code @Permission("业务码")}，
 *       链路会变成「切面 → SDK → Feign 回源 → 切面 → …」直到 StackOverflowError；
 *       带内置码（如 {@code Permission.LOGIN}）同样致命，因为 Feign 调用不带登录态，
 *       切面第 2 步 {@code userInfo.isEmpty()} 会直接 401</li>
 *   <li><b>回源端点必须放在 {@code /internal/} 下</b>。否则它对外可达，调用方能传任意
 *       userId 枚举他人完整权限码清单，用于反推平台角色配置</li>
 * </ol>
 * 这两类错误在编译期和启动期都发现不了（切面只在运行时被 AOP 织入，路径可达性要等网关路由
 * 一起加载才暴露），所以用反射把不变量固化成测试。
 */
public class InternalEndpointPermissionInvariantTest {

	@Test
	public void internalEndpointsHaveNoPermissionAnnotation() {
		List<String> offenders = new ArrayList<>();
		for (Method m : AuthPermissionInternalControllerClient.class.getDeclaredMethods()) {
			if (m.isAnnotationPresent(Permission.class)) {
				offenders.add(m.getName() + " " + Arrays.toString(m.getAnnotations()));
			}
		}
		Assert.assertTrue("internal 端点不允许出现 @Permission（会造成鉴权死循环或 401）：" + offenders,
				offenders.isEmpty());
	}

	@Test
	public void internalControllerExposesLookupEndpoint() throws NoSuchMethodException {
		// 反向断言：确保上面的"零 @Permission"不是因为我什么都不反射而空过一遍
		Method m = AuthPermissionInternalControllerClient.class
				.getDeclaredMethod("getUserPermissions", Long.class, Integer.class);
		Assert.assertTrue("回源入口应保留 @GetMapping，否则 AuthFeignClient 拿不到权限码",
				m.isAnnotationPresent(GetMapping.class));
	}

	@Test
	public void feignClientTargetsInternalPath() {
		String path = AuthFeignClient.class.getAnnotation(FeignClient.class).path();
		Assert.assertTrue("AuthFeignClient.path 必须指向 internal 端点，实际为: " + path,
				path.startsWith("/internal/"));
	}

	@Test
	public void feignClientHasSingleLookupMethod() {
		// 这个客户端一旦新增接受任意 userId 的方法，等于开了一条越权枚举权限码的通道
		Assert.assertEquals("AuthFeignClient 应只保留 getUserPermissions 一个回源方法",
				Arrays.asList("getUserPermissions"),
				Arrays.stream(AuthFeignClient.class.getDeclaredMethods())
						.map(Method::getName).sorted().toList());
	}
}

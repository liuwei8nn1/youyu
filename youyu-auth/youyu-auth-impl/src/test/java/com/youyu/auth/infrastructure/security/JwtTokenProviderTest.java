package com.youyu.auth.infrastructure.security;

import com.youyu.auth.api.JwtTokenProvider;
import com.youyu.common.context.UserInfo;
import com.youyu.common.context.UserType;
import com.youyu.common.exception.AuthFailException;
import org.junit.Assert;
import org.junit.Test;

public class JwtTokenProviderTest {

	@Test
	public void testGenerateToken() throws InterruptedException {
		// 测试生成 JWT 逻辑
		// JWT HMAC-SHA 算法要求密钥至少 256 位(32字节)
		String secret = "this-is-a-secure-jwt-secret-key-for-testing-purpose"; // 48字节,满足要求
		JwtTokenProvider jwtTokenProvider = new JwtTokenProvider(secret, 60 * 60 * 24 * 30, 60 * 60 * 24 * 15);
		UserInfo userInfo = UserInfo.builder()
				.sid(1L)
				.userId(1L)
				.username("admin")
				.userType(UserType.STAFF.getValue())
				.roles("PLATFORM_ADMIN")
				.deviceId(123456L)
				// 平台员工：merchantId 为 0，不受商户数据边界约束
				.merchantId(UserInfo.PLATFORM_MERCHANT_ID)
				.isOwner(false)
				.lastVerifiedAt(1_800_000_000L)
				.build();
		String accessToken = jwtTokenProvider.generateAccessToken(userInfo);
		jwtTokenProvider.validateToken(accessToken);
		System.out.println(accessToken);
		Assert.assertNotNull(accessToken);

		// 解析回来应与写入时一致
		UserInfo parsed = jwtTokenProvider.getUserInfo(jwtTokenProvider.validateToken(accessToken));
		Assert.assertEquals(userInfo.getUserId(), parsed.getUserId());
		Assert.assertEquals(userInfo.getUserType(), parsed.getUserType());
		Assert.assertEquals("PLATFORM_ADMIN", parsed.getRoles());
		Assert.assertEquals(userInfo.getDeviceId(), parsed.getDeviceId());
		Assert.assertEquals(Long.valueOf(0L), parsed.getMerchantId());
		Assert.assertEquals(Long.valueOf(1_800_000_000L), parsed.getLastVerifiedAt());
		Assert.assertTrue("平台员工 merchantId 应为 0 并识别为平台员工", parsed.isPlatformStaff());
		Assert.assertFalse(parsed.isMerchantStaff());
		Assert.assertFalse(parsed.isOwnerAccount());
	}

	@Test
	public void testGenerateTokenForMerchantStaff() {
		String secret = "this-is-a-secure-jwt-secret-key-for-testing-purpose";
		JwtTokenProvider jwtTokenProvider = new JwtTokenProvider(secret, 3600, 86400);
		UserInfo userInfo = UserInfo.builder()
				.sid(2L)
				.userId(2L)
				.username("merchant_owner")
				.userType(UserType.STAFF.getValue())
				.roles("MERCHANT_OWNER")
				.deviceId(888L)
				.merchantId(10L)
				.isOwner(true)
				.build();
		UserInfo parsed = jwtTokenProvider.getUserInfo(jwtTokenProvider.validateToken(jwtTokenProvider.generateAccessToken(userInfo)));
		Assert.assertEquals(Long.valueOf(10L), parsed.getMerchantId());
		Assert.assertTrue("商户主账号应保留 isOwner", parsed.isOwnerAccount());
		Assert.assertTrue("商户员工应识别为商户员工", parsed.isMerchantStaff());
	}

	@Test
	public void testInvalidTokenShouldBeAuthFail401() {
		JwtTokenProvider jwtTokenProvider = new JwtTokenProvider(
				"this-is-a-secure-jwt-secret-key-for-testing-purpose", 3600, 86400);
		try {
			jwtTokenProvider.validateToken("not-a-valid-jwt");
			Assert.fail("expected AuthFailException");
		} catch (AuthFailException e) {
			// 无效令牌是认证失败（401 + 401001），不是 ClientFault 的 400 参数不合法
			Assert.assertEquals("401001", e.code());
			Assert.assertEquals(401, e.httpStatus());
		}
	}
}

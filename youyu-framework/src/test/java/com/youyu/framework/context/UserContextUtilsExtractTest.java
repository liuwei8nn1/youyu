package com.youyu.framework.context;

import java.util.HashMap;
import java.util.Map;

import com.youyu.common.context.UserInfo;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link UserContextUtils#extract(HttpServletRequest)} 的回归测试。
 * <p>
 * 网关 {@code JwtFilter} 只在值非 null 时才写 header，而 {@code extract()} 解析可选头时
 * 用的 {@code NumberUtil.getLong(Object)} 内部是 {@code value.toString()}，传 null 直接 NPE。
 * 于是<b>顾客</b>和<b>平台员工</b>（都没有 {@code YY-Merchant-Id}）必 NPE，
 * {@code GlobalLogFilter} 在请求最前面调它，直接变 500。
 * <p>
 * 只有商户员工能过，是因为 Feign 内部调用不带 {@code YY-User-Id} 会在缺 userId 那步
 * early return，走不到出问题的几行 —— 用商户账号开发时测不出来。
 */
class UserContextUtilsExtractTest {

    @Test
    @DisplayName("只有 YY-User-Id 时其余字段为 null，不能抛 NPE（顾客 / 平台员工的真实形态）")
    void missingOptionalHeadersShouldYieldNullNotThrow() {
        // 顾客登录后经网关转发：只有 userId 一定在，YY-Merchant-Id 一定不在
        final HttpServletRequest request = request(Map.of(
                UserContextUtils.USER_ID_HEADER, "1001"));

        final UserInfo userInfo = UserContextUtils.extract(request);

        assertEquals(1001L, userInfo.getUserId());
        assertNull(userInfo.getMerchantId(), "顾客没有商户归属，merchantId 必须为 null");
        assertNull(userInfo.getSid());
        assertNull(userInfo.getUserType());
        assertNull(userInfo.getDeviceId());
        // 关键断言：这一串 null 之前是 NPE
        assertFalse(userInfo.isMerchantStaff());
        assertTrue(!userInfo.isEmpty(), "有 userId 就不算 empty");
    }

    @Test
    @DisplayName("平台员工：merchantId 为 0 视为平台身份，可见全平台数据")
    void platformStaffHasZeroMerchantId() {
        final HttpServletRequest request = request(Map.of(
                UserContextUtils.USER_ID_HEADER, "1",
                UserContextUtils.SID_HEADER, "1",
                UserContextUtils.USER_TYPE_HEADER, "2",
                UserContextUtils.MERCHANT_ID_HEADER, "0"));

        final UserInfo userInfo = UserContextUtils.extract(request);

        assertEquals(0L, userInfo.getMerchantId());
        assertTrue(userInfo.isPlatformStaff(), "STAFF + merchantId 为 0 = 平台员工");
        assertFalse(userInfo.isMerchantStaff());
    }

    @Test
    @DisplayName("商户员工：merchantId 正常解析，被判定为商户身份")
    void merchantStaffMerchantIdIsParsed() {
        final HttpServletRequest request = request(Map.of(
                UserContextUtils.USER_ID_HEADER, "2",
                UserContextUtils.SID_HEADER, "2",
                UserContextUtils.USER_TYPE_HEADER, "2",
                UserContextUtils.MERCHANT_ID_HEADER, "10"));

        final UserInfo userInfo = UserContextUtils.extract(request);

        assertEquals(10L, userInfo.getMerchantId());
        assertTrue(userInfo.isMerchantStaff());
        assertFalse(userInfo.isPlatformStaff());
    }

    @Test
    @DisplayName("全部 header 都在时逐字段正确还原")
    void allHeadersAreRestored() {
        final HttpServletRequest request = request(Map.of(
                UserContextUtils.USER_ID_HEADER, "2",
                UserContextUtils.SID_HEADER, "2",
                UserContextUtils.USER_NAME_HEADER, "merchant_owner",
                UserContextUtils.USER_TYPE_HEADER, "2",
                UserContextUtils.USER_ROLES_HEADER, "MERCHANT_OWNER",
                UserContextUtils.DEVICE_ID_HEADER, "77",
                UserContextUtils.MERCHANT_ID_HEADER, "1",
                UserContextUtils.IS_OWNER_HEADER, "true"));

        final UserInfo userInfo = UserContextUtils.extract(request);

        assertEquals(2L, userInfo.getUserId());
        assertEquals(2L, userInfo.getSid());
        assertEquals("merchant_owner", userInfo.getUsername());
        assertEquals(2, userInfo.getUserType());
        assertEquals("MERCHANT_OWNER", userInfo.getRoles());
        assertEquals(77L, userInfo.getDeviceId());
        assertEquals(1L, userInfo.getMerchantId());
        assertTrue(userInfo.isOwnerAccount());
    }

    @Test
    @DisplayName("缺 YY-User-Id 直接返回 EMPTY，不去解析其它 header")
    void missingUserIdReturnsEmptyWithoutParsing() {
        // Feign 内部调用就是这个形态：什么都不带
        final UserInfo userInfo = UserContextUtils.extract(request(Map.of()));

        assertSame(UserInfo.EMPTY, userInfo);
        assertTrue(userInfo.isEmpty());

        // request 为 null 同样返回 EMPTY
        assertSame(UserInfo.EMPTY, UserContextUtils.extract(null));
    }

    @Test
    @DisplayName("空串 header 视为缺失，不参与数值解析")
    void blankHeaderTreatedAsMissing() {
        final HttpServletRequest request = request(Map.of(
                UserContextUtils.USER_ID_HEADER, "1",
                UserContextUtils.MERCHANT_ID_HEADER, "",
                UserContextUtils.SID_HEADER, ""));

        final UserInfo userInfo = UserContextUtils.extract(request);

        assertNull(userInfo.getMerchantId());
        assertNull(userInfo.getSid());
    }

    /**
     * 造一个只按 Map 查 header 的 request 桩
     */
    private static HttpServletRequest request(final Map<String, String> headers) {
        final Map<String, String> map = new HashMap<>(headers);
        return (HttpServletRequest) java.lang.reflect.Proxy.newProxyInstance(
                UserContextUtilsExtractTest.class.getClassLoader(),
                new Class<?>[]{HttpServletRequest.class},
                (proxy, method, args) -> {
                    if ("getHeader".equals(method.getName()) && args != null && args.length == 1) {
                        return map.get(args[0]);
                    }
                    return null;
                });
    }
}

package com.youyu.common.exception;

import com.youyu.common.constant.BaseI18nKey;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

/**
 * 异常工厂的契约测试：
 * <ul>
 *   <li>异常类的 {@code of(ErrorCode)} / {@code withKey(ErrorCode)} 只接受 fault 匹配的码，写错异常类直接炸；</li>
 *   <li>httpStatus 由码表那一行给出（协议级码覆盖 fault 默认值），不是异常类自己写死的；</li>
 *   <li>纯数字 msgKey 在 ErrorSpec 构造期就被拦下（防止把业务码当 key 传）。</li>
 * </ul>
 */
public class ExceptionFactoryTest {

    @Test
    public void matchingFaultBuildsSpecFromCodeTable() {
        BusinessFaultException business = BusinessFaultException.of(GenericErrorCode.CONFLICT);
        assertEquals("409001", business.code());
        assertEquals(BaseI18nKey.COMMON_CONCURRENT_CONFLICT, business.getMessage());
        assertEquals(Fault.BUSINESS, business.fault());
        assertEquals(200, business.httpStatus());

        BusinessFaultException tokenExpired = BusinessFaultException.of(GenericErrorCode.ACCESS_TOKEN_EXPIRED);
        assertEquals("401002", tokenExpired.code());
        assertEquals(200, tokenExpired.httpStatus());

        RateLimitException rateLimit = RateLimitException.of(GenericErrorCode.TOO_MANY_REQUESTS);
        assertEquals(429, rateLimit.httpStatus());

        AuthFailException auth = AuthFailException.of(GenericErrorCode.UNAUTHORIZED);
        assertEquals("401001", auth.code());
        assertEquals(401, auth.httpStatus());

        PermissionException permission = PermissionException.of(GenericErrorCode.PERMISSION_DENIED);
        assertEquals("403002", permission.code());
        assertEquals(403, permission.httpStatus());

        // 协议级码：fault 是 CLIENT，状态取码表声明的 405（不跟随 fault 默认的 400）
        ClientFaultException notAllowed = ClientFaultException.of(GenericErrorCode.METHOD_NOT_ALLOWED);
        assertEquals("405", notAllowed.code());
        assertEquals(405, notAllowed.httpStatus());

        // 入参唯一键已存在：CLIENT 侧的 400002，与业务级 409004 分属不同 fault、不能互相套用
        ClientFaultException exists = ClientFaultException.withKey(
                GenericErrorCode.PARAM_ALREADY_EXISTS, BaseI18nKey.COMMON_RESOURCE_ALREADY_EXISTS);
        assertEquals("400002", exists.code());
        assertEquals(400, exists.httpStatus());
        assertThrows(IllegalArgumentException.class,
                () -> BusinessFaultException.of(GenericErrorCode.PARAM_ALREADY_EXISTS));
    }

    @Test
    public void mismatchedFaultIsProgrammingError() {
        // 码表说 200（BUSINESS），不能用 AuthFailException 抛成 401
        assertThrows(IllegalArgumentException.class,
                () -> AuthFailException.of(GenericErrorCode.ACCESS_TOKEN_EXPIRED));
        assertThrows(IllegalArgumentException.class,
                () -> AuthFailException.withKey(GenericErrorCode.REFRESH_TOKEN_EXPIRED, "test.key"));
        // 业务码不能被 Client / Permission / RateLimit 异常套走
        assertThrows(IllegalArgumentException.class,
                () -> ClientFaultException.of(GenericErrorCode.CONFLICT));
        assertThrows(IllegalArgumentException.class,
                () -> PermissionException.of(GenericErrorCode.CONFLICT));
        assertThrows(IllegalArgumentException.class,
                () -> RateLimitException.of(GenericErrorCode.UNAUTHORIZED));
        // 反向：401 的码不能塞进业务拒绝
        assertThrows(IllegalArgumentException.class,
                () -> BusinessFaultException.of(GenericErrorCode.UNAUTHORIZED));
    }

    @Test
    public void pureDigitMsgKeyIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> BusinessFaultException.of("401001"));
        assertThrows(IllegalArgumentException.class,
                () -> BusinessFaultException.withKey(GenericErrorCode.CONFLICT, "409001"));
    }

    @Test
    public void protocolNotFoundAndBusinessNotFoundAreDifferentCodes() {
        // 路由不存在：真实 404
        ClientFaultException notFound = ClientFaultException.of(GenericErrorCode.NOT_FOUND);
        assertEquals("404", notFound.code());
        assertEquals(404, notFound.httpStatus());
        assertEquals(Fault.CLIENT, notFound.fault());

        // 业务上查不到：200 + 404001
        BusinessFaultException resourceNotFound = BusinessFaultException.of(GenericErrorCode.RESOURCE_NOT_FOUND);
        assertEquals("404001", resourceNotFound.code());
        assertEquals(200, resourceNotFound.httpStatus());
        assertEquals(Fault.BUSINESS, resourceNotFound.fault());
    }

    }
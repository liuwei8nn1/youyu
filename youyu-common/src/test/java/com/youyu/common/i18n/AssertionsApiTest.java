package com.youyu.common.i18n;

import com.youyu.common.exception.GenericErrorCode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;

import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.exception.ClientFaultException;
import org.junit.Test;

/**
 * 断言入口的协议测试。
 * <p>
 * 盯的是「断言失败抛哪种异常」这件事本身 —— 它决定 HTTP 状态（400 还是 200 + 业务码），
 * 也盯一个更隐蔽的回归：{@code assertNotNull} 的实现如果写成调用自己（同签名重载），
 * 每次调用都会 {@code StackOverflowError}，而且「通过」的路径也炸，靠业务测试很难定位。
 * 因此每个重载都覆盖「通过 / 失败」两条路径。
 */
public class AssertionsApiTest {

    @Test
    public void assertParamShouldPassValueThrough() {
        Object value = new Object();
        assertSame(value, AssertParam.assertNotNull(value, "test.key"));
        assertSame(value, AssertParam.assertNotNull(value, "test.key", "arg"));
        assertSame(value, AssertParam.assertNotNull(value, "test.key", "arg", 1));
        assertSame(value, AssertParam.assertNotNull(value));
    }

    @Test
    public void assertParamShouldThrowClientFaultWithKey() {
        assertEquals("test.key",
                assertThrows(ClientFaultException.class, () -> AssertParam.assertNotNull(null, "test.key")).msgKey());
        assertEquals("test.key",
                assertThrows(ClientFaultException.class,
                        () -> AssertParam.assertNotNull(null, "test.key", "arg")).msgKey());
        assertEquals(BaseI18nKey.COMMON_INVALID_PARAM,
                assertThrows(ClientFaultException.class, () -> AssertParam.assertNotNull(null)).msgKey());
    }

    @Test
    public void assertParamShouldThrowClientFaultWithArgs() {
        ClientFaultException ex = assertThrows(ClientFaultException.class,
                () -> AssertParam.assertNotNull(null, "test.key", 3, 50));
        assertEquals("test.key", ex.msgKey());
        assertEquals(2, ex.args().length);
        assertEquals(3, ex.args()[0]);
        assertEquals(50, ex.args()[1]);
    }

    @Test
    public void assertParamTrueShouldKeepPassPredicateSemantics() {
        AssertParam.assertTrue(true, "test.key");
        AssertParam.assertFalse(false, "test.key");
        assertEquals("test.key",
                assertThrows(ClientFaultException.class, () -> AssertParam.assertTrue(false, "test.key")).msgKey());
        assertEquals("test.key",
                assertThrows(ClientFaultException.class, () -> AssertParam.assertFalse(true, "test.key")).msgKey());
    }

    @Test
    public void assertBusinessShouldThrowBusinessFaultNotClientFault() {
        // 业务拒绝是 200 + 业务码，参数错误是 400：类型搞混会让「库存不足」变成 4xx 污染面板
        assertEquals("test.key",
                assertThrows(BusinessFaultException.class,
                        () -> AssertBusiness.assertNotNull(null, "test.key")).msgKey());
        assertEquals("test.key",
                assertThrows(BusinessFaultException.class,
                        () -> AssertBusiness.assertNotNull(null, "test.key", "arg")).msgKey());
        assertEquals("test.key",
                assertThrows(BusinessFaultException.class,
                        () -> AssertBusiness.assertTrue(false, "test.key")).msgKey());
    }

    @Test
    public void assertBusinessShouldPassValueThrough() {
        Object value = new Object();
        assertSame(value, AssertBusiness.assertNotNull(value, "test.key"));
        assertSame(value, AssertBusiness.assertNotNull(value, "test.key", "arg"));
    }

    @Test
    public void assertBusinessWithCodeShouldCarryExplicitCode() {
        BusinessFaultException ex = assertThrows(BusinessFaultException.class,
                () -> AssertBusiness.assertTrueWithCode(false, GenericErrorCode.CONFLICT, "test.key"));
        assertEquals("409001", ex.code());
        BusinessFaultException failed = assertThrows(BusinessFaultException.class,
                () -> AssertBusiness.failWithCode(GenericErrorCode.CONFLICT, "test.key"));
        assertEquals("409001", failed.code());
    }
}

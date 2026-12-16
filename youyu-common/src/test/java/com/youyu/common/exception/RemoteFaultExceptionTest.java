package com.youyu.common.exception;

import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.i18n.I18N;
import com.youyu.common.model.Result;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

/**
 * 远端失败透传的契约测试：
 * <ul>
 *   <li>透传时直接用下游已渲染文案，{@code getMessage()} 就是原文；</li>
 *   <li>fault 由远端 HTTP 状态推导，不接受调用方自报；</li>
 *   <li>拿不到可用文案时走本地码表兜底（构造时解析成文案）；</li>
 *   <li>{@link RemoteResults#unwrap} 把「HTTP 200 + 业务码」转成同一个远端异常。</li>
 * </ul>
 */
public class RemoteFaultExceptionTest {

    @Before
    public void setUp() {
        // 本测试断言「构造时已渲染」的最终文案：不装 MessageSource 时解析结果就是 key 本身
        I18N.messageSource = null;
    }

    @After
    public void tearDown() {
        I18N.messageSource = null;
    }

    @Test
    public void passThroughKeepsStatusCodeAndRenderedMessage() {
        RemoteFaultException ex = RemoteFaultException.passThrough(
                400, "400101", "新鲜头像文件不合法", null, null);

        assertEquals(400, ex.httpStatus());
        assertEquals(Fault.CLIENT, ex.fault());
        assertEquals("400101", ex.code());
        assertEquals("新鲜头像文件不合法", ex.getMessage());
    }

    @Test
    public void businessPassthroughStaysHttp200AndKeepsExt() {
        RemoteFaultException ex = RemoteFaultException.passThrough(
                200, "409002", "库存不足", "ext-data", null);

        assertEquals(200, ex.httpStatus());
        assertEquals(Fault.BUSINESS, ex.fault());
        assertEquals("409002", ex.code());
        assertEquals("ext-data", ex.spec().ext());
        assertEquals("库存不足", ex.getMessage());
    }

    @Test
    public void faultIsDerivedFromStatus() {
        assertEquals(Fault.BUSINESS, RemoteFaultException.faultOf(200));
        assertEquals(Fault.UNAUTHORIZED, RemoteFaultException.faultOf(401));
        assertEquals(Fault.FORBIDDEN, RemoteFaultException.faultOf(403));
        assertEquals(Fault.RATE_LIMIT, RemoteFaultException.faultOf(429));
        assertEquals(Fault.CLIENT, RemoteFaultException.faultOf(404));
        assertEquals(Fault.CLIENT, RemoteFaultException.faultOf(422));
        assertEquals(Fault.SERVER, RemoteFaultException.faultOf(502));
        assertEquals(Fault.SERVER, RemoteFaultException.faultOf(503));
    }

    @Test
    public void blankMessageFallsBackToLocalCodeTableMessage() {
        RemoteFaultException ex = RemoteFaultException.fallback(503, null, null);
        assertEquals(503, ex.httpStatus());
        assertEquals(Fault.SERVER, ex.fault());
        assertEquals(GenericErrorCode.SERVICE_UNAVAILABLE.code(), ex.code());
        assertEquals(BaseI18nKey.COMMON_SERVICE_UNAVAILABLE, ex.getMessage());

        // 码表未建模的状态：码镜像状态值，文案按责任归属取通用 key
        RemoteFaultException unmodeled = RemoteFaultException.fallback(422, null, null);
        assertEquals(422, unmodeled.httpStatus());
        assertEquals("422", unmodeled.code());
        assertEquals(BaseI18nKey.COMMON_INVALID_PARAM, unmodeled.getMessage());
    }

    @Test
    public void passThroughWithoutStatusDefaultsToHttp200() {
        RemoteFaultException ex = RemoteFaultException.passThrough("404001", "商品不存在", "ext-value");
        assertEquals(200, ex.httpStatus());
        assertEquals(Fault.BUSINESS, ex.fault());
        assertEquals("404001", ex.code());
        assertEquals("商品不存在", ex.getMessage());

        RemoteFaultException noMessage = RemoteFaultException.passThrough("404001", " ");
        assertEquals(200, noMessage.httpStatus());
        assertEquals(Fault.BUSINESS, noMessage.fault());
        assertEquals(BaseI18nKey.MESSAGE_ERROR, noMessage.getMessage());
    }

    @Test
    public void passThroughWithoutMessageDelegatesToFallback() {
        RemoteFaultException ex = RemoteFaultException.passThrough(400, "400002", "  ", null, null);
        assertEquals(400, ex.httpStatus());
        assertEquals("400002", ex.code());
        assertEquals(BaseI18nKey.COMMON_INVALID_PARAM, ex.getMessage());
    }

    @Test
    public void invalidStatusIsProgrammingError() {
        assertThrows(IllegalArgumentException.class,
                () -> RemoteFaultException.passThrough(0, "1", "x", null, null));
        assertThrows(IllegalArgumentException.class,
                () -> RemoteFaultException.passThrough(600, "1", "x", null, null));
    }

    @Test
    public void successCodeCannotBePassedThroughAsFailure() {
        assertThrows(IllegalArgumentException.class,
                () -> RemoteFaultException.passThrough(Result.SUCCESS, "操作成功"));
        assertThrows(IllegalArgumentException.class,
                () -> RemoteFaultException.fallback(200, Result.SUCCESS, null));
        assertThrows(IllegalArgumentException.class,
                () -> RemoteFaultException.passThrough(200, null, "远端失败", null, null));
        assertThrows(IllegalArgumentException.class,
                () -> RemoteFaultException.passThrough(200, " ", "远端失败", null, null));
        assertEquals(GenericErrorCode.BUSINESS_FAILED.code(),
                RemoteFaultException.fallback(200, null, null).code());
    }

    @Test
    public void resultOverloadPassesThroughFailuresAndRejectsNullOrSuccess() {
        RemoteFaultException ex = RemoteFaultException.passThrough(Result.error("404001", "商品不存在"));
        assertEquals(200, ex.httpStatus());
        assertEquals("404001", ex.code());
        assertEquals("商品不存在", ex.getMessage());

        assertThrows(IllegalArgumentException.class,
                () -> RemoteFaultException.passThrough(Result.success("ok")));
        RemoteFaultException nullResult = RemoteFaultException.passThrough(null);
        assertEquals(Fault.SERVER, nullResult.fault());
        assertEquals(500, nullResult.httpStatus());
    }

    @Test
    public void serverFaultAcceptsServerCodesAndPreservesCause() {
        RuntimeException cause = new RuntimeException("connection refused");
        RemoteFaultException ex = RemoteFaultException.serverFault(GenericErrorCode.SERVICE_UNAVAILABLE, cause);
        assertEquals(503, ex.httpStatus());
        assertEquals(Fault.SERVER, ex.fault());
        assertEquals(cause, ex.getCause());
        assertThrows(IllegalArgumentException.class,
                () -> RemoteFaultException.serverFault(GenericErrorCode.RESOURCE_NOT_FOUND, null));
    }

    @Test
    public void unwrapReturnsDataOnSuccessAndThrowsSameRemoteExceptionOnFailure() {
        assertEquals("ok", RemoteResults.unwrap(Result.success("ok")));

        RemoteFaultException ex = assertThrows(RemoteFaultException.class,
                () -> RemoteResults.unwrap(Result.error("404001", "商品不存在")));
        assertEquals(200, ex.httpStatus());
        assertEquals(Fault.BUSINESS, ex.fault());
        assertEquals("404001", ex.code());
        assertEquals("商品不存在", ex.getMessage());

        // 包装层没拿到结果：按服务端故障兜底，不当成「成功」
        RemoteFaultException nullResult = assertThrows(RemoteFaultException.class,
                () -> RemoteResults.unwrap(null));
        assertEquals(500, nullResult.httpStatus());
        assertEquals(Fault.SERVER, nullResult.fault());
    }
}

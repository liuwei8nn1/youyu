package com.youyu.gateway.util;

import com.alibaba.fastjson2.JSONObject;
import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.exception.GenericErrorCode;
import com.youyu.common.i18n.I18N;
import com.youyu.common.util.JsonUtil;
import com.youyu.gateway.config.GatewayGlobalExceptionHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * {@link GatewayErrorWriter} 的协议契约测试：状态取 {@code code.httpStatus()}、码取 {@code code.code()}，
 * 文案按 key 解析（这里只挂空的 StaticMessageSource，未命中返回 key 本身）。
 */
class GatewayErrorWriterTest {

    @BeforeEach
    void setUp() {
        StaticMessageSource messageSource = new StaticMessageSource();
        messageSource.setUseCodeAsDefaultMessage(true);
        I18N.messageSource = messageSource;
    }

    @AfterEach
    void tearDown() {
        I18N.messageSource = null;
    }

    private static MockServerWebExchange newExchange() {
        return MockServerWebExchange.from(MockServerHttpRequest.get("/api/probe").build());
    }

    private static JSONObject body(MockServerWebExchange exchange) {
        return JsonUtil.parseObject(exchange.getResponse().getBodyAsString().block());
    }

    @Test
    void unauthorizedWrites401WithCodeFromTable() {
        MockServerWebExchange exchange = newExchange();
        GatewayErrorWriter.write(exchange, GenericErrorCode.UNAUTHORIZED).block();

        assertEquals(HttpStatusCode.valueOf(401), exchange.getResponse().getStatusCode());
        assertEquals("401001", body(exchange).getString("code"));
        assertEquals(BaseI18nKey.NOT_LOGGED_IN, body(exchange).getString("message"));
    }

    @Test
    void accessTokenExpiredIsHttp200BizCode() {
        MockServerWebExchange exchange = newExchange();
        GatewayErrorWriter.write(exchange, GenericErrorCode.ACCESS_TOKEN_EXPIRED, BaseI18nKey.AUTH_ACCESS_TOKEN_EXPIRED)
                .block();

        assertEquals(HttpStatus.OK.value(), exchange.getResponse().getStatusCode().value());
        assertEquals("401002", body(exchange).getString("code"));
    }

    @Test
    void writeByStatusUsesProtocolCodeWhenModeled() {
        MockServerWebExchange exchange = newExchange();
        GatewayErrorWriter.write(exchange, 503).block();

        assertEquals(503, exchange.getResponse().getStatusCode().value());
        assertEquals("503", body(exchange).getString("code"));
        assertEquals(BaseI18nKey.COMMON_SERVICE_UNAVAILABLE, body(exchange).getString("message"));
    }

    @Test
    void writeByStatusMirrorsUnmodeledStatus() {
        MockServerWebExchange exchange = newExchange();
        GatewayErrorWriter.write(exchange, 422).block();

        assertEquals(422, exchange.getResponse().getStatusCode().value());
        assertEquals("422", body(exchange).getString("code"));
        assertEquals(BaseI18nKey.COMMON_INVALID_PARAM, body(exchange).getString("message"));
    }

    @Test
    void gatewayExceptionHandlerGoesThroughWriter() {
        MockServerWebExchange exchange = newExchange();
        new GatewayGlobalExceptionHandler()
                .handle(exchange, new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT, "timeout"))
                .block();

        assertEquals(504, exchange.getResponse().getStatusCode().value());
        assertEquals("504", body(exchange).getString("code"));
        assertEquals(BaseI18nKey.COMMON_GATEWAY_TIMEOUT, body(exchange).getString("message"));
    }
}
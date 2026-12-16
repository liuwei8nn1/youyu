package com.youyu.framework.security.digest;

import java.nio.charset.StandardCharsets;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * RequestDigestFilter 出口错误码测试：摘要类错误必须走码表（400 + 码 "400"），
 * 不能再把自造的 DIGEST_ERROR / DIGEST_REQUIRED 写进响应体。
 */
class RequestDigestFilterTest {

    private static final FilterChain NOOP_CHAIN = (request, response) -> {
    };

    @Test
    void missingDigestShouldUseCodeTableParamInvalid() throws Exception {
        RequestDigestProperties properties = new RequestDigestProperties();
        RequestDigestFilter filter = new RequestDigestFilter(properties);

        MockHttpServletRequest request = formPostRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, NOOP_CHAIN);

        assertEquals(400, response.getStatus());
        String body = response.getContentAsString(StandardCharsets.UTF_8);
        assertTrue(body.contains("\"code\":\"400\""), body);
        assertTrue(!body.contains("DIGEST_REQUIRED"), body);
    }

    @Test
    void mismatchedDigestShouldUseCodeTableParamInvalid() throws Exception {
        RequestDigestProperties properties = new RequestDigestProperties();
        RequestDigestFilter filter = new RequestDigestFilter(properties);

        MockHttpServletRequest request = formPostRequest();
        request.addHeader("YY-Digest", "sha-256-form=:AAAA:");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, NOOP_CHAIN);

        assertEquals(400, response.getStatus());
        String body = response.getContentAsString(StandardCharsets.UTF_8);
        assertTrue(body.contains("\"code\":\"400\""), body);
        assertTrue(!body.contains("DIGEST_ERROR"), body);
    }

    private static MockHttpServletRequest formPostRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/demo/form");
        request.setContentType("application/x-www-form-urlencoded");
        request.setContent("a=1".getBytes(StandardCharsets.UTF_8));
        request.addParameter("a", "1");
        return request;
    }
}
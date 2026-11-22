package com.youyu.framework.security.digest;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * YY-Digest 原始 body 摘要工具单元测试
 */
class RequestDigestTest {

    private static final byte[] BODY = "{\"phone\":\"13800000000\"}".getBytes(StandardCharsets.UTF_8);

    @Test
    void computeAndMatch() {
        String header = RequestDigest.compute(BODY);
        assertTrue(header.startsWith("sha-256=:"));
        assertTrue(RequestDigest.matches(header, BODY));
    }

    @Test
    void tamperedBodyShouldFail() {
        String header = RequestDigest.compute(BODY);
        byte[] tampered = "{\"phone\":\"13900000000\"}".getBytes(StandardCharsets.UTF_8);
        assertFalse(RequestDigest.matches(header, tampered));
    }

    @Test
    void emptyBodyShouldMatch() {
        assertTrue(RequestDigest.matches(RequestDigest.compute(new byte[0]), new byte[0]));
    }

    @Test
    void acceptsLegacyFormatWithoutColons() {
        String base64 = Base64.getEncoder().encodeToString(sha256(BODY));
        assertTrue(RequestDigest.matches("sha-256=" + base64, BODY));
    }

    @Test
    void acceptsMultipleDigestsAndPicksSha256() {
        String header = RequestDigest.compute(BODY) + ", sha-512=:AAAA:";
        assertTrue(RequestDigest.matches(header, BODY));
    }

    @Test
    void rejectsFormAlgorithmForRawBody() {
        String formHeader = RequestDigest.compute(ParamDigest.ALGORITHM, BODY);
        assertTrue(formHeader.startsWith("sha-256-form=:"));
        assertFalse(RequestDigest.matches(formHeader, BODY));
    }

    @Test
    void rejectsUnsupportedAlgorithm() {
        assertFalse(RequestDigest.matches("sha-512=:AAAA:", BODY));
    }

    @Test
    void rejectsMalformedHeader() {
        assertFalse(RequestDigest.matches("sha-256=:not-base64!:", BODY));
        assertFalse(RequestDigest.matches("", BODY));
        assertFalse(RequestDigest.matches(null, BODY));
    }

    private static byte[] sha256(byte[] body) {
        try {
            return java.security.MessageDigest.getInstance("SHA-256").digest(body);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}

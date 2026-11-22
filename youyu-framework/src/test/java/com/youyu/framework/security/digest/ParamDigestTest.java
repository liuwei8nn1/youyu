package com.youyu.framework.security.digest;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ParamDigestTest {

    @Test
    void rejectsRawBodyAlgorithm() {
        Map<String, String[]> params = new LinkedHashMap<>();
        params.put("a", new String[]{"1"});
        String rawHeader = RequestDigest.compute(ParamDigest.canonicalBytes(params));
        assertFalse(ParamDigest.matches(rawHeader, params));
    }

    private static String canonical(Map<String, String[]> params) {
        return new String(ParamDigest.canonicalBytes(params), StandardCharsets.UTF_8);
    }

    @Test
    void emptyParams() {
        assertEquals("", canonical(Map.of()));
    }

    @Test
    void keysAndValuesAreSorted() {
        Map<String, String[]> params = new LinkedHashMap<>();
        params.put("b", new String[]{"2"});
        params.put("a", new String[]{"9", "1"});
        // key 升序；同 key 的多值也升序
        assertEquals("a=1&a=9&b=2", canonical(params));
    }

    @Test
    void plusAndSpaceAreEncoded() {
        Map<String, String[]> params = new LinkedHashMap<>();
        params.put("a b", new String[]{"x+y"});
        assertEquals("a%20b=x%2By", canonical(params));
    }

    @Test
    void reservedCharsAreEncoded() {
        Map<String, String[]> params = new LinkedHashMap<>();
        params.put("k", new String[]{"a&b=c!*'()%"});
        assertEquals("k=a%26b%3Dc%21%2A%27%28%29%25", canonical(params));
    }

    @Test
    void chineseIsEncodedAsUtf8() {
        Map<String, String[]> params = new LinkedHashMap<>();
        params.put("名字", new String[]{"刘伟"});
        String value = canonical(params);
        assertTrue(value.startsWith("%E5%90%8D%E5%AD%97="), value);
    }

    @Test
    void nullValueBecomesEmpty() {
        Map<String, String[]> params = new LinkedHashMap<>();
        params.put("a", new String[]{null});
        assertEquals("a=", canonical(params));
    }

    @Test
    void matchesAndRejects() {
        Map<String, String[]> params = new LinkedHashMap<>();
        params.put("orderNo", new String[]{"1001"});
        String digest = ParamDigest.compute(params);
        assertTrue(digest.startsWith("sha-256-form=:"));

        assertTrue(ParamDigest.matches(digest, params));

        Map<String, String[]> tampered = new LinkedHashMap<>();
        tampered.put("orderNo", new String[]{"1002"});
        assertFalse(ParamDigest.matches(digest, tampered));
    }
}

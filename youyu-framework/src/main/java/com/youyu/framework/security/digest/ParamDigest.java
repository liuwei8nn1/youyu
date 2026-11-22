package com.youyu.framework.security.digest;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 表单参数摘要（YY-Digest 的 sha-256-form 模式）工具
 * <p>
 * {@code application/x-www-form-urlencoded} 的 body 由 Servlet 容器解析成参数 Map，
 * 原始字节不再可用；因此表单不复用 {@link RequestDigest}（它是对 raw body 字节的摘要），
 * 改用「参数规范化字符串」的 SHA-256：
 * <ol>
 *   <li>取 {@code request.getParameterMap()}（容器已把 query 与 body 合并）；</li>
 *   <li>key 按字典序升序；同一个 key 的多个 value 也按字典序升序；</li>
 *   <li>key/value 使用 RFC 3986 规则重新编码（只保留 {@code A-Z a-z 0-9 - . _ ~}）；</li>
 *   <li>拼成 {@code key=value}，段之间用 {@code &}；</li>
 *   <li>SHA-256 后按 {@code sha-256-form=:BASE64:} 输出。</li>
 * </ol>
 * 这样与参数顺序、{@code +}/{@code %20} 的写法差异无关，只与参数内容有关。
 * 前端必须按完全相同的规则实现，否则会 400。
 */
public final class ParamDigest {

    /** 表单参数摘要的算法标识 */
    public static final String ALGORITHM = "sha-256-form";

    private ParamDigest() {
    }

    /**
     * 计算参数的摘要头值
     *
     * @param params 容器解析后的参数（query + body 合并）
     * @return {@code sha-256-form=:BASE64:}
     */
    public static String compute(Map<String, String[]> params) {
        return RequestDigest.compute(ALGORITHM, canonicalBytes(params));
    }

    /**
     * 校验参数与摘要头是否一致
     */
    public static boolean matches(String headerValue, Map<String, String[]> params) {
        return RequestDigest.matches(ALGORITHM, headerValue, canonicalBytes(params));
    }

    /**
     * 把参数 Map 规范化成字节串
     * <p>
     * 包级可见，方便单测直接断言规范化结果。
     */
    static byte[] canonicalBytes(Map<String, String[]> params) {
        if (params == null || params.isEmpty()) {
            return new byte[0];
        }
        List<String> keys = new ArrayList<>(params.keySet());
        keys.sort(String::compareTo);

        StringBuilder canonical = new StringBuilder();
        for (String key : keys) {
            String[] values = params.get(key);
            List<String> sortedValues = new ArrayList<>(values == null ? 1 : values.length);
            if (values != null) {
                for (String value : values) {
                    sortedValues.add(value == null ? "" : value);
                }
            }
            if (sortedValues.isEmpty()) {
                sortedValues.add("");
            }
            sortedValues.sort(String::compareTo);

            for (String value : sortedValues) {
                if (canonical.length() > 0) {
                    canonical.append('&');
                }
                canonical.append(encode(key)).append('=').append(encode(value));
            }
        }
        return canonical.toString().getBytes(StandardCharsets.UTF_8);
    }

    /**
     * RFC 3986 百分号编码：只保留 unreserved 字符，其余按 UTF-8 字节编码
     */
    static String encode(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        StringBuilder encoded = new StringBuilder(value.length());
        for (byte b : value.getBytes(StandardCharsets.UTF_8)) {
            int code = b & 0xFF;
            char ch = (char) code;
            if ((ch >= 'A' && ch <= 'Z')
                    || (ch >= 'a' && ch <= 'z')
                    || (ch >= '0' && ch <= '9')
                    || ch == '-' || ch == '.' || ch == '_' || ch == '~') {
                encoded.append(ch);
            } else {
                encoded.append('%');
                encoded.append(Character.toUpperCase(Character.forDigit(code >> 4, 16)));
                encoded.append(Character.toUpperCase(Character.forDigit(code & 0x0F, 16)));
            }
        }
        return encoded.toString();
    }
}

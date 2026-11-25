package com.youyu.common.util;

/**
 * 客户端真实 IP 解析（纯字符串逻辑，不依赖 Servlet/WebFlux 类型，两个栈共用）。
 * <p>
 * 解析顺序：{@code X-Real-IP} → {@code X-Forwarded-For} 第一个 → TCP 对端 → {@code unknown}。
 * <p>
 * 头的正确性由链路上第一个可信写头代理（Ingress realip / 云 SLB 写头）保证；
 * 网关与业务服务端口不对外暴露（Ingress 是唯一入口），客户端无法绕过代理直连伪造这些头。
 */
public abstract class ClientIpResolver {

    private static final String UNKNOWN = "unknown";

    private ClientIpResolver() {
    }

    /**
     * 解析客户端真实 IP。
     *
     * @param xRealIp        X-Real-IP 头原值（可为 null）
     * @param xForwardedFor  X-Forwarded-For 头原值，多值逗号分隔取第一个（可为 null）
     * @param remoteAddr     TCP 对端地址，作为兜底（可为 null）
     * @return 客户端 IP；三者皆不可用时返回 {@code unknown}
     */
    public static String resolve(String xRealIp, String xForwardedFor, String remoteAddr) {
        if (isValid(xRealIp)) {
            return xRealIp.trim();
        }
        if (isValid(xForwardedFor)) {
            return xForwardedFor.split(",")[0].trim();
        }
        return remoteAddr == null || remoteAddr.isBlank() ? UNKNOWN : remoteAddr;
    }

    private static boolean isValid(String value) {
        return value != null && !value.isBlank() && !UNKNOWN.equalsIgnoreCase(value.trim());
    }
}

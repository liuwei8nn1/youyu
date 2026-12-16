package com.youyu.gateway.config;

import java.util.Arrays;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsWebFilter;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;

/**
 * 网关 CORS 严格配置
 * <p>
 * 只允许 {@code youyu.cors.allowed-origins} 白名单内的 Origin 跨域访问。
 * <p>
 * {@code *} 虽被支持（用于需要开放给任意来源的公开接口场景），但<strong>强烈建议不要使用</strong>：
 * 一旦配 {@code *} 会等同放开全部来源。若确实配置了 {@code *}，本配置会<strong>强制关闭
 * allow-credentials</strong>（浏览器规范禁止 {@code *} 与凭证并存），避免凭据泄露。
 * <p>
 * 当前开发环境前端走 vite proxy 同源转发，尚未真正跨域；此配置为上线后跨域访问兜底。
 * <p>
 * 配置示例（application.yml）：
 * <pre>{@code
 * youyu:
 *   cors:
 *     allowed-origins: http://localhost:3000,https://admin.example.com
 *     allow-credentials: false
 *     max-age: 3600
 * }</pre>
 *
 * @author demo
 */
@Configuration
public class CorsConfig {

    @Value("${youyu.cors.allowed-origins:}")
    private String allowedOrigins;

    @Value("${youyu.cors.allow-credentials:false}")
    private boolean allowCredentials;

    @Value("${youyu.cors.max-age:3600}")
    private long maxAge;

    @Bean
    public CorsWebFilter corsWebFilter() {
        CorsConfiguration config = new CorsConfiguration();

        // Origin 白名单：未配置或为空时默认只放行本地开发地址
        List<String> origins = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
        if (origins.isEmpty()) {
            origins = List.of("http://localhost:3000", "http://127.0.0.1:3000");
        }

        // 支持配置 *（开放全部来源），但强烈建议不要用；配 * 时强制关闭凭证，避免凭据泄露
        boolean allowAll = origins.contains("*");
        if (allowAll) {
            config.setAllowedOriginPatterns(List.of("*"));
        } else {
            config.setAllowedOrigins(origins);
        }

        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        // X-Server-Time：前端用它校正本机时钟偏差（YY-Timestamp 有 60 秒时间窗，本机时间不准会全线验签失败 401 / 401001）。
        //               自定义头不在 CORS 安全列表内，跨域下不显式 expose 就读不到。
        // Date：同上，兜底来源（网关未注入时的退化路径）。
        // Content-Range / Accept-Ranges：文件下载的断点续传（206）需要读总长度与范围。
        config.setExposedHeaders(List.of("Authorization", "Content-Disposition",
                "X-Server-Time", "Date", "Content-Range", "Accept-Ranges"));
        // 配 * 时不允许携带凭证（浏览器规范：Access-Control-Allow-Origin:* 与 withCredentials 互斥）
        config.setAllowCredentials(allowCredentials && !allowAll);
        config.setMaxAge(maxAge);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return new CorsWebFilter(source);
    }
}

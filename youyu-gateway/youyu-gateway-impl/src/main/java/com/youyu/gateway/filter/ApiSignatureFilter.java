package com.youyu.gateway.filter;

import com.youyu.common.model.Result;
import com.youyu.framework.cache.redis.RedisKeys;
import com.youyu.gateway.config.ApiSignProperties;
import tools.jackson.core.JacksonException;
import com.youyu.common.util.JacksonJsonUtil;
import tools.jackson.databind.json.JsonMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * API 签名验证过滤器（全局过滤器）
 * <p>
 * 执行顺序：第一个执行（order = -2），在 JwtFilter 之前
 * <p>
 * 职责：
 * 1. 校验请求签名，防止请求参数被篡改
 * 2. 校验时间戳，防止过期请求
 * 3. 将 YY-Digest 纳入签名，网关不读请求体也能保证请求体完整性
 * <p>
 * 签名算法：HMAC-SHA256(AppSecret, 规范化字符串)，规范化字符串使用 \n 分隔，避免字段拼接歧义：
 * <pre>
 * appId \n timestamp \n nonce \n method \n rawPath \n sortedQuery \n digest
 * </pre>
 * 网关只校验签名，不缓存请求体；请求体完整性由下游服务的 RequestDigestFilter 复核：
 * 原始 body 用 {@code sha-256}，表单用 {@code sha-256-form}，共用 {@code YY-Digest} 头。
 */
@Slf4j
@Component
public class ApiSignatureFilter implements GlobalFilter, Ordered {

    /** 签名字段分隔符，避免 appId/nonce 等相邻字段拼接产生歧义 */
    private static final String FIELD_SEPARATOR = "\n";

    /** 客户端签名头，统一 YY- 前缀，避免与第三方或基础设施请求头冲突 */
    private static final String HEADER_APP_ID = "YY-App-Id";
    private static final String HEADER_TIMESTAMP = "YY-Timestamp";
    private static final String HEADER_NONCE = "YY-Nonce";
    private static final String HEADER_SIGNATURE = "YY-Signature";

    /** 统一请求摘要头：原始 body 用 sha-256，表单用 sha-256-form，网关只纳入签名、不读 Body */
    private static final String HEADER_DIGEST = "YY-Digest";

    /** nonce 允许的字符集与长度，避免非法字符被拼进 Redis Key */
    private static final Pattern NONCE_PATTERN = Pattern.compile("[A-Za-z0-9._~-]{1,128}");

    private final ApiSignProperties apiSignProperties;
    private final ObjectProvider<ReactiveStringRedisTemplate> redisTemplateProvider;
    private final JsonMapper objectMapper = JacksonJsonUtil.applyDefaults(JsonMapper.builder()).build();

    public ApiSignatureFilter(ApiSignProperties apiSignProperties,
                              ObjectProvider<ReactiveStringRedisTemplate> redisTemplateProvider) {
        this.apiSignProperties = apiSignProperties;
        this.redisTemplateProvider = redisTemplateProvider;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        // 如果未开启验签，直接放行；是否校验完全由 api-sign.enabled 配置控制
        if (!apiSignProperties.isEnabled()) {
            return chain.filter(exchange);
        }
        // 已开启验签但未配置任何密钥时实际不会校验，给出显式告警，避免「开了验签却静默失效」
        if (apiSignProperties.getSecrets().isEmpty()) {
            log.warn("api-sign.enabled=true 但未配置 secrets，验签实际未生效，所有请求直接放行");
            return chain.filter(exchange);
        }

        ServerHttpRequest request = exchange.getRequest();

        // CORS 预检（OPTIONS）由浏览器自动发起，不会带自定义签名头；
        // 预检不改变任何服务端状态，跳过验签不扩大攻击面，否则跨域请求会在预检阶段全部失败
        if (HttpMethod.OPTIONS.equals(request.getMethod())) {
            return chain.filter(exchange);
        }

        String appId = request.getHeaders().getFirst(HEADER_APP_ID);
        
        // 根据 AppId 获取对应的密钥
        String secret = apiSignProperties.getSecrets().get(appId);
        if (!StringUtils.hasText(secret)) {
            log.warn("Unknown AppId: {}", appId);
            return writeErrorResponse(exchange, HttpStatus.UNAUTHORIZED, "Invalid AppId");
        }
        String timestamp = request.getHeaders().getFirst(HEADER_TIMESTAMP);
        String nonce = request.getHeaders().getFirst(HEADER_NONCE);
        String signature = request.getHeaders().getFirst(HEADER_SIGNATURE);
        String digest = request.getHeaders().getFirst(HEADER_DIGEST);

        // 基础参数校验
        if (!StringUtils.hasText(appId) || !StringUtils.hasText(timestamp) || 
            !StringUtils.hasText(nonce) || !StringUtils.hasText(signature)) {
            return writeErrorResponse(exchange, HttpStatus.BAD_REQUEST, "Missing signature headers");
        }

        // nonce 只允许安全字符，避免拼进 Redis Key 时被注入；先于时间戳校验，非法 nonce 不必再解析时间戳
        if (!NONCE_PATTERN.matcher(nonce).matches()) {
            return writeErrorResponse(exchange, HttpStatus.BAD_REQUEST, "Invalid nonce format");
        }

        // 时间戳校验（防重放）
        try {
            long requestTime = Long.parseLong(timestamp);
            long currentTime = System.currentTimeMillis() / 1000;
            if (Math.abs(currentTime - requestTime) > apiSignProperties.getTimeWindow()) {
                return writeErrorResponse(exchange, HttpStatus.UNAUTHORIZED, "Request expired");
            }
        } catch (NumberFormatException e) {
            return writeErrorResponse(exchange, HttpStatus.BAD_REQUEST, "Invalid timestamp format");
        }

        // 强校验模式只对真正带 body 的请求生效；GET / 空 body 不应被误杀
        if (apiSignProperties.isRequireRequestDigest() && hasRequestBody(request)
                && !StringUtils.hasText(digest)) {
            return writeErrorResponse(exchange, HttpStatus.UNAUTHORIZED, "Missing body digest");
        }

        // 签名校验：请求行 + 查询串 + 摘要头全部纳入，网关不读取请求体
        String signStr = buildSignString(appId, timestamp, nonce, request, digest);
        String calculatedSign = calculateHmacSha256(signStr, secret);

        // 常量时间比较，避免签名比对的时序侧信道
        if (!MessageDigest.isEqual(calculatedSign.getBytes(StandardCharsets.UTF_8),
                signature.getBytes(StandardCharsets.UTF_8))) {
            log.warn("API Signature verification failed for path: {}", request.getURI().getRawPath());
            return writeErrorResponse(exchange, HttpStatus.UNAUTHORIZED, "Invalid signature");
        }

        // 验签通过后再消费 nonce：先验签可以避免未授权请求白白占用 nonce 存储
        return consumeNonce(appId, nonce, request.getMethod())
                .flatMap(result -> switch (result) {
                    case OK -> chain.filter(exchange);
                    case DUPLICATE -> {
                        log.warn("检测到请求重放，nonce 已被使用: appId={}, nonce={}", appId, nonce);
                        yield writeErrorResponse(exchange, HttpStatus.UNAUTHORIZED, "Duplicate request");
                    }
                    case UNAVAILABLE -> {
                        log.error("Nonce 存储不可用，拒绝状态变更请求以避免重放窗口: appId={}, nonce={}", appId, nonce);
                        yield writeErrorResponse(exchange, HttpStatus.SERVICE_UNAVAILABLE,
                                "Nonce storage unavailable");
                    }
                });
    }

    /**
     * nonce 消费结果三态：仅 {@link NonceResult#OK} 允许继续
     */
    private enum NonceResult {
        /** 无需消费，或首次消费成功 */
        OK,
        /** nonce 已被使用，判定为重放 */
        DUPLICATE,
        /** nonce 存储不可用 */
        UNAVAILABLE
    }

    /**
     * 一次性消费 nonce
     * <p>
     * 必须在所有网关实例间共享，因此使用 Redis SETNX；TTL 覆盖整个时间窗并留出余量，
     * 否则多实例时钟偏差会留出重放窗口。
     * <p>
     * 降级策略按方法语义区分：
     * <ul>
     *   <li>状态变更请求（POST/PUT/PATCH/DELETE）：Redis 不可用时 <b>fail-closed</b>，返回
     *       {@link NonceResult#UNAVAILABLE}。宁可短暂阻断写操作，也不能在 Redis 故障期间
     *       留下重放窗口——写操作一旦被重放，后果不可逆。</li>
     *   <li>只读请求（仅 ALL 模式会走到这里）：fail-open，避免缓存抖动阻断读流量。</li>
     * </ul>
     */
    private Mono<NonceResult> consumeNonce(String appId, String nonce, HttpMethod method) {
        if (!apiSignProperties.isNonceEnabled() || !requiresNonce(method)) {
            return Mono.just(NonceResult.OK);
        }
        ReactiveStringRedisTemplate redisTemplate = redisTemplateProvider.getIfAvailable();
        if (redisTemplate == null) {
            return Mono.just(degradeOnStorageUnavailable(method, appId, nonce, null));
        }
        String key = RedisKeys.calcSignNonceKey(appId, nonce);
        return redisTemplate.opsForValue()
                .setIfAbsent(key, "1", Duration.ofSeconds(apiSignProperties.getNonceTtlSeconds()))
                .map(acquired -> acquired ? NonceResult.OK : NonceResult.DUPLICATE)
                .onErrorResume(e -> Mono.just(degradeOnStorageUnavailable(method, appId, nonce, e)));
    }

    /**
     * 存储不可用时的降级决策：状态变更请求 fail-closed，只读请求 fail-open
     * <p>
     * 能走到这里说明 {@code requiresNonce(method)} 为 true。ALL 模式下 GET/HEAD 等
     * 只读方法也会被纳入 nonce，此时存储故障不应阻断读流量，故 fail-open；
     * 其余（STATE_CHANGING 下的写方法）一律 fail-closed。
     */
    private NonceResult degradeOnStorageUnavailable(HttpMethod method, String appId, String nonce, Throwable cause) {
        boolean readOnly = HttpMethod.GET.equals(method) || HttpMethod.HEAD.equals(method)
                || HttpMethod.OPTIONS.equals(method) || HttpMethod.TRACE.equals(method);
        if (readOnly) {
            log.warn("Nonce 存储不可用，只读请求降级放行: appId={}, nonce={}", appId, nonce, cause);
            return NonceResult.OK;
        }
        log.error("Nonce 存储不可用，状态变更请求 fail-closed: appId={}, nonce={}", appId, nonce, cause);
        return NonceResult.UNAVAILABLE;
    }

    /**
     * 当前请求是否需要消费 nonce
     * <p>
     * STATE_CHANGING 模式只覆盖会改变状态的 POST/PUT/PATCH/DELETE；
     * GET/HEAD/OPTIONS 等只读请求即使被重放也不会产生写副作用，跳过 Redis 以降低压力。
     */
    private boolean requiresNonce(HttpMethod method) {
        if (apiSignProperties.getNonceType() == ApiSignProperties.NonceType.ALL) {
            return true;
        }
        return HttpMethod.POST.equals(method)
                || HttpMethod.PUT.equals(method)
                || HttpMethod.PATCH.equals(method)
                || HttpMethod.DELETE.equals(method);
    }

    /**
     * 构建规范化待签名字符串
     * <p>
     * 字段顺序固定、使用 \n 分隔；查询串按整段 "name=value" 字典序排序，
     * 客户端按同样规则拼装即可得到一致结果。
     */
    private String buildSignString(String appId, String timestamp, String nonce,
                                   ServerHttpRequest request, String digest) {
        return appId + FIELD_SEPARATOR
                + timestamp + FIELD_SEPARATOR
                + nonce + FIELD_SEPARATOR
                + request.getMethod().name() + FIELD_SEPARATOR
                + request.getURI().getRawPath() + FIELD_SEPARATOR
                + canonicalQuery(request.getURI().getRawQuery()) + FIELD_SEPARATOR
                + (digest == null ? "" : digest);
    }

    /**
     * 请求是否真的带 body：有 Content-Length 或 Transfer-Encoding。
     * 网关不读 body，只能用这两个头做保守判断，避免 require 模式误杀 GET / HEAD。
     */
    private boolean hasRequestBody(ServerHttpRequest request) {
        return request.getHeaders().getContentLength() > 0
                || request.getHeaders().getFirst(HttpHeaders.TRANSFER_ENCODING) != null;
    }

    /**
     * 查询串规范化：按 "name=value" 片段字典序排序后重新拼接，空查询串返回空字符串
     */
    private String canonicalQuery(String rawQuery) {
        if (!StringUtils.hasText(rawQuery)) {
            return "";
        }
        return Arrays.stream(rawQuery.split("&"))
                .filter(StringUtils::hasText)
                .sorted()
                .collect(Collectors.joining("&"));
    }

    /**
     * 计算 HMAC-SHA256 签名
     */
    private String calculateHmacSha256(String data, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            SecretKeySpec keySpec = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
            mac.init(keySpec);
            byte[] hash = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(hash);
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new RuntimeException("Failed to calculate HMAC-SHA256", e);
        }
    }

    /**
     * 写入错误响应
     */
    private Mono<Void> writeErrorResponse(ServerWebExchange exchange, HttpStatus status, String message) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);

        Result<Void> result = Result.error("SIGN_ERROR", message);
        try {
            byte[] bytes = objectMapper.writeValueAsBytes(result);
            DataBuffer buffer = response.bufferFactory().wrap(bytes);
            return response.writeWith(Mono.just(buffer));
        } catch (JacksonException e) {
            log.error("Serialize error response failed", e);
            return response.setComplete();
        }
    }

    @Override
    public int getOrder() {
        // 在 JwtFilter (-1) 之前执行
        return -2;
    }
}

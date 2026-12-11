package com.youyu.gateway.filter;

import com.youyu.common.model.Result;
import com.youyu.common.constant.ApiHeaderConstants;
import com.youyu.common.util.ResponseKeyDeriver;
import com.youyu.gateway.config.ApiSignProperties;
import com.youyu.gateway.nonce.NonceResult;
import com.youyu.gateway.nonce.NonceStore;
import tools.jackson.core.JacksonException;
import com.youyu.common.util.JacksonJsonUtil;
import tools.jackson.databind.json.JsonMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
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
import java.util.Base64;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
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

    /** nonce 允许的字符集与长度，避免非法字符被拼进 Redis Key */
    private static final Pattern NONCE_PATTERN = Pattern.compile("[A-Za-z0-9._~-]{1,128}");

    /**
     * 文件本体上传通道：豁免「请求体摘要」校验。
     * <p>
     * 只豁免 {@code YY-Digest} 一项，<b>验签 / 时间窗 / nonce 全部照常生效</b>：
     * <ul>
     *   <li>body 就是文件本体，篡改 body 等于换了个文件，该威胁由 confirm 阶段的
     *       大小 + MIME + 文件头校验覆盖，摘要没有对应的威胁可防；</li>
     *   <li>客户端算不了：{@code crypto.subtle.digest} 不支持流式，必须整块读进内存；</li>
     *   <li>与 S3 直传保持同一套前端代码：直连时不能带任何自定义头。</li>
     * </ul>
     * 硬编码而非配置：漏配会让所有文件上传直接 401，属于「配置忘了就炸」。
     */
    private static final java.util.List<String> UPLOAD_PATHS = java.util.List.of(
            "/api/basics/file/put");

    /** 签名算法名，同时用于按线程复用 Mac 实例 */
    private static final String HMAC_ALGORITHM = "HmacSHA256";

    /**
     * 复用的 HMAC 实例（按线程）。
     * <p>
     * {@code Mac} <b>不是线程安全的</b>：它是有状态的加密引擎（SunJCE 的 {@code HmacCore}
     * 持有 {@code md}、{@code k_ipad}、{@code k_opad}、{@code first}，{@code Mac} 自身还有
     * {@code initialized} / {@code serviceIterator}），{@code init} 重写 key schedule、
     * {@code update} 推进 digest 状态、{@code doFinal} 结算并重置。多线程共享会互相踩状态，
     * 实测两线程共享一个实例算 300 轮，结果几乎全错（300/295 轮），<b>且不抛异常</b> ——
     * 静默返回错误签名，是验签场景最恶劣的失败模式（合法请求全部 401，日志里只有 Invalid signature）。
     * <p>
     * 但 Reactor 事件循环线程在<b>同步段</b>内串行执行，且 {@code init()} 会重置密钥与内部状态，
     * 所以按线程复用与每次新建等价。实例数 = 事件循环线程数（约 2×核数），内存 KB 级。
     * <p>
     * 不用全局 {@code synchronized}：那会把所有请求的验签串行化，在事件循环上争锁属于反模式；
     * ThreadLocal 零争用，也更简单。
     * <p>
     * <b>唯一风险是同一线程内的重入</b>：若将来在签名计算过程中回调再调本方法，
     * 会拿到同一个实例并踩掉正在计算的状态。当前方法纯同步、无回调、无递归，故安全；
     * 往这条路加逻辑时不要嵌套调用。
     * <p>
     * <b>为什么值得复用</b>：{@code Mac.getInstance} 每次都要走 JCA 的 provider 查找 +
     * 实例化，未充分预热时单次 10–30 μs，比真正的 HMAC 计算（几十字节输入约 1–2 μs）
     * 还贵一个量级。这是签名链路上最值得省的一笔，而不是响应头那几十纳秒。
     */
    private static final ThreadLocal<Mac> HMAC = ThreadLocal.withInitial(() -> {
        try {
            return Mac.getInstance(HMAC_ALGORITHM);
        } catch (NoSuchAlgorithmException e) {
            // JVM 必须提供 HmacSHA256（JDK 规范要求），走到这里说明运行环境本身有问题
            throw new IllegalStateException("JVM 不支持 " + HMAC_ALGORITHM, e);
        }
    });

    private final ApiSignProperties apiSignProperties;
    private final NonceStore nonceStore;
    private final JsonMapper objectMapper = JacksonJsonUtil.applyDefaults(JsonMapper.builder()).build();

    public ApiSignatureFilter(ApiSignProperties apiSignProperties, NonceStore nonceStore) {
        this.apiSignProperties = apiSignProperties;
        this.nonceStore = nonceStore;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange rawExchange, GatewayFilterChain chain) {
        // 无条件剥离客户端伪造的场景头：只有验签通过后才按 appId 重新注入，
        // 否则关闭验签 / 豁免路径 / OPTIONS 时，客户端可以自报 YY-Client-Scene 影响下游行为
        final ServerWebExchange exchange = stripInternalHeaders(rawExchange);
        // 如果未开启验签，直接放行；是否校验完全由 youyu.api-sign.enabled 配置控制
        if (!apiSignProperties.isEnabled()) {
            return chain.filter(exchange);
        }
        // 已开启验签但未配置任何客户端时实际不会校验，给出显式告警，避免「开了验签却静默失效」
        if (apiSignProperties.getClients().isEmpty()) {
            log.warn("youyu.api-sign.enabled=true 但未配置 clients，验签实际未生效，所有请求直接放行");
            return chain.filter(exchange);
        }

        ServerHttpRequest request = exchange.getRequest();

        // CORS 预检（OPTIONS）由浏览器自动发起，不会带自定义签名头；
        // 预检不改变任何服务端状态，跳过验签不扩大攻击面，否则跨域请求会在预检阶段全部失败
        if (HttpMethod.OPTIONS.equals(request.getMethod())) {
            return chain.filter(exchange);
        }

        // 配置化的整条豁免：仅用于浏览器无法附加请求头的端点（文件下载，靠 URL 令牌授权）。
        // 与「上传豁免摘要」不同——上传仍走完整验签，只豁免 YY-Digest。
        if (isSignSkipped(request)) {
            return chain.filter(exchange);
        }

        String appId = request.getHeaders().getFirst(ApiHeaderConstants.APP_ID);

        // AppId 对应的密钥与客户端场景（场景随 appId 一起配置，避免另一套 appId 映射）
        ApiSignProperties.Client client = apiSignProperties.getClients().get(appId);
        if (client == null || !StringUtils.hasText(client.getSecret())) {
            log.warn("Unknown AppId: {}", appId);
            return writeErrorResponse(exchange, HttpStatus.UNAUTHORIZED, "Invalid AppId");
        }
        String secret = client.getSecret();
        // 用该 appId 的 secret 派生响应加密密钥并注入下游：
        // 多 appId 各自 secret 不同也能正确加密，服务端不再依赖本地配置的 secret
        String respKey = Base64.getEncoder().encodeToString(ResponseKeyDeriver.derive(secret));
        String timestamp = request.getHeaders().getFirst(ApiHeaderConstants.TIMESTAMP);
        String nonce = request.getHeaders().getFirst(ApiHeaderConstants.NONCE);
        String signature = request.getHeaders().getFirst(ApiHeaderConstants.SIGNATURE);
        String digest = request.getHeaders().getFirst(ApiHeaderConstants.DIGEST);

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

        // 强校验模式只对真正带 body 的请求生效；GET / 空 body 不应被误杀。
        // 文件本体上传通道豁免摘要（原因见 UPLOAD_PATHS），其余校验项不受影响。
        if (apiSignProperties.isRequireRequestDigest() && hasRequestBody(request)
                && !StringUtils.hasText(digest) && !isUploadPath(request)) {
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

        // 验签通过后再消费 nonce：先验签可以避免未授权请求白白占用 nonce 存储。
        // 是否需要消费由「开关 + 方法语义」决定，具体存哪儿交给 NonceStore（redis / local）。
        if (!apiSignProperties.isNonceEnabled() || !requiresNonce(request.getMethod())) {
            return chain.filter(withInternalHeaders(exchange, client.getScene(), respKey));
        }
        return nonceStore.consume(appId, nonce, request.getMethod())
                .flatMap(result -> switch (result) {
                    case OK -> chain.filter(withInternalHeaders(exchange, client.getScene(), respKey));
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
     * 移除客户端传入的内部头，作为可信注入前的兜底。
     */
    private ServerWebExchange stripInternalHeaders(ServerWebExchange exchange) {
        if (exchange.getRequest().getHeaders().getFirst(ApiHeaderConstants.CLIENT_SCENE) == null
                && exchange.getRequest().getHeaders().getFirst(ApiHeaderConstants.RESP_KEY) == null) {
            return exchange;
        }
        ServerHttpRequest mutated = exchange.getRequest().mutate()
                .headers(headers -> {
                    headers.remove(ApiHeaderConstants.CLIENT_SCENE);
                    headers.remove(ApiHeaderConstants.RESP_KEY);
                })
                .build();
        return exchange.mutate().request(mutated).build();
    }

    /**
     * 写入网关注入的内部请求头：客户端场景 + 响应加密密钥。
     * <p>
     * 两个头都先移除客户端传入的值再写入，防止伪造。
     */
    private ServerWebExchange withInternalHeaders(ServerWebExchange exchange, String scene, String respKey) {
        String effectiveScene = StringUtils.hasText(scene) ? scene : "API";
        ServerHttpRequest mutated = exchange.getRequest().mutate()
                .headers(headers -> {
                    headers.remove(ApiHeaderConstants.CLIENT_SCENE);
                    headers.set(ApiHeaderConstants.CLIENT_SCENE, effectiveScene);
                    headers.remove(ApiHeaderConstants.RESP_KEY);
                    headers.set(ApiHeaderConstants.RESP_KEY, respKey);
                })
                .build();
        return exchange.mutate().request(mutated).build();
    }

    /**
     * 当前请求是否需要消费 nonce
     * <p>
     * STATE_CHANGING 模式只覆盖会改变状态的 POST/PUT/PATCH/DELETE；
     * GET/HEAD/OPTIONS 等只读请求即使被重放也不会产生写副作用，<b>跳过整个 nonce 环节</b>，
     * 高并发下这部分流量完全不碰 Redis。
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
     * 是否文件本体上传通道（豁免请求体摘要，见 {@link #UPLOAD_PATHS}）。
     */
    private boolean isUploadPath(ServerHttpRequest request) {
        String path = request.getURI().getRawPath();
        if (path == null) {
            return false;
        }
        String normalized = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
        return UPLOAD_PATHS.contains(normalized);
    }

    /**
     * 是否配置里整条豁免验签的路径。
     * <p>
     * 支持两种写法：
     * <ul>
     *   <li>{@code /api/basics/file/download}：精确匹配；</li>
     *   <li>{@code /f/**}：前缀匹配（含 {@code /f} 本身）。用于「路径里带标识符」的公开端点，
     *       这类路径没法逐个枚举 —— 例如短链 {@code /f/{code}}。</li>
     * </ul>
     */
    private boolean isSignSkipped(ServerHttpRequest request) {
        java.util.List<String> skipPaths = apiSignProperties.getSkipPaths();
        if (skipPaths == null || skipPaths.isEmpty()) {
            return false;
        }
        String path = request.getURI().getRawPath();
        if (path == null) {
            return false;
        }
        String normalized = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
        for (String rule : skipPaths) {
            if (!StringUtils.hasText(rule)) {
                continue;
            }
            if (rule.endsWith("/**")) {
                String prefix = rule.substring(0, rule.length() - 3);
                if (normalized.equals(prefix) || normalized.startsWith(prefix + "/")) {
                    return true;
                }
            } else if (rule.equals(normalized)) {
                return true;
            }
        }
        return false;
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
     * <p>
     * 复用线程私有的 {@code Mac}，每次只重设密钥（{@code init} 同时完成状态重置）。
     */
    private String calculateHmacSha256(String data, String secret) {
        try {
            Mac mac = HMAC.get();
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM));
            byte[] hash = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(hash);
        } catch (InvalidKeyException e) {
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

        Result<Void> result = Result.error(Result.SIGN_ERROR, message);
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

package com.youyu.framework.metrics;

import com.youyu.common.exception.Fault;
import com.youyu.common.exception.GenericErrorCode;
import com.youyu.common.i18n.I18N;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * 只统计「HTTP 状态码表达不了的那部分失败」，不重复记 HTTP 层已有的信息。
 * <p>
 * <b>指标分工（每个问题只认一个来源，避免同一个错误被数好几次）</b>
 * <ul>
 *   <li>入口 4xx/5xx 率、入口耗时 → 网关 {@code http_server_requests{application="gateway-service"}}。
 *       一次请求在网关和后端各产生一条 series，<b>跨 application 不要相加</b>；</li>
 *   <li>单个服务自身的错误与耗时 → 该服务的 {@code http_server_requests}，只用于下钻，不求和；</li>
 *   <li>限流 / 熔断 / 系统保护 → {@code youyu_sentinel_block_total}
 *       （限流已是真实 429，但状态码不区分 flow/param_flow/degrade）；</li>
 *   <li>token 续期基线 → {@code gateway_auth_failures_total{reason}}；</li>
 *   <li>业务规则失败明细 → {@code youyu_api_business_errors_total{code}}；</li>
 *   <li><b>HTTP 200 掩盖的失败</b>（只有 {@code Fault.BUSINESS}）→ 本类的 {@code youyu.api.errors{fault,uri}}；</li>
 *   <li>i18n 文案缺失 → {@code youyu.i18n.missing{key}}。</li>
 * </ul>
 * 现在只有 {@code Fault.BUSINESS} 会被记进来：{@code CLIENT} 已提升为真实 4xx、{@code AUTH} 是 401/403、
 * {@code RATE_LIMIT} 是 429、{@code SERVER} 是 5xx —— 它们都由 {@code http_server_requests} 覆盖。
 * 上一版要同时记 {@code validation} 和 {@code domain} 两类，是因为「参数错误」一半在 4xx、一半在 200，
 * 大盘上必须心算相加；状态码收敛后这个分裂消失了。
 * <p>
 * {@code uri} 标签取 Spring 的控制器模板（{@code /order/{id}}，不是真实路径），基数可控。
 * 只有 {@code fault} 没有 {@code uri} 时，能看出「200 掩盖的失败涨了 3 倍」却看不出是哪个接口 ——
 * 这是上一版最实际的缺口。
 * <p>
 * 拿不到 {@link MeterRegistry}（没装 Actuator）时整体 no-op，不影响启动。
 */
public class ApiErrorMetrics {

    private static final Logger log = LoggerFactory.getLogger(ApiErrorMetrics.class);

    public static final String ERROR_METRIC = "youyu.api.errors";
    public static final String BUSINESS_REASON_METRIC = "youyu.api.business.reasons";
    public static final String BUSINESS_ERROR_METRIC = "youyu.api.business.errors";
    public static final String I18N_MISSING_METRIC = "youyu.i18n.missing";

    /** 拿不到控制器模板时的兜底 uri 标签（如非 MVC 派发的请求） */
    public static final String UNMAPPED_URI = "unmapped";

    /**
     * 业务码的合法形态：纯数字、1~8 位。
     * <p>
     * 指标维度是<b>无上限的基数风险</b>：一个把 {@code code} 拼成 {@code "库存不足-商品" + id} 的地方
     * 就能在一小时内造出上万个 series，把 Prometheus 内存打满。码值本该来自码表（{@code ErrorCode}），
     * 这里做运行期兜底：不合法就不建 series，只打一条 warn（同一码只打一次）。
     */
    private static final Pattern CODE_PATTERN = Pattern.compile("[0-9]{1,8}");

    /** i18n key 的合法形态：点分的标识符，长度有上限 —— 同上，防动态 key 打爆基数 */
    private static final Pattern I18N_KEY_PATTERN = Pattern.compile("[A-Za-z0-9_.-]{1,80}");

    /** uri 标签长度上限：正常是控制器模板（几十字符），超长说明被塞了原始路径 */
    private static final int MAX_URI_LENGTH = 120;

    /** 已经 warn 过的非法码，避免每个请求刷一行日志 */
    private final Set<String> warnedCodes = ConcurrentHashMap.newKeySet();

    private final Set<String> warnedKeys = ConcurrentHashMap.newKeySet();

    private final @Nullable MeterRegistry registry;

    /** 业务码 Counter：码值来自代码常量，数量有限但编译期不可枚举，按需 cached */
    private final Map<String, Counter> businessCounters = new ConcurrentHashMap<>();

    /** i18n 缺失 Counter：key 来自断言 / 注解 / 常量类，数量有限，按需 cached */
    private final Map<String, Counter> i18nMissingCounters = new ConcurrentHashMap<>();

    public ApiErrorMetrics(ObjectProvider<MeterRegistry> registryProvider) {
        this.registry = registryProvider.getIfAvailable();
        // 缺 key 上报收口到 I18N：断言、DTO 注解、表单校验、MQ 消费者全路径都能被记到，
        // 不需要在 handler 里判断「这串字符像不像 key」
        I18N.setMissingKeyListener(this::recordMissingI18nKey);
    }

    /**
     * 记一次「HTTP 200 掩盖的失败」+ 业务码下钻。
     *
     * @param fault 责任归属，作为 {@code fault} 标签（目前只有 {@code BUSINESS} 会走到这里）
     * @param code  响应体业务码；通用兜底码（400 / 400001 / 500）不进业务码维度，
     *              否则 TopN 会被垃圾值占满
     * @param msgKey 业务原因的文案 key，不带译文和动态参数
     * @param uri   控制器模板，见 {@link #UNMAPPED_URI}
     */
    public void recordMasked(Fault fault, String code, String uri, @Nullable String msgKey) {
        if (registry == null || fault != Fault.BUSINESS) {
            // 只有 BUSINESS 的 HTTP 状态是 200，其他 fault 都有真实状态码，
            // 再记一份就是同一个错误两条曲线。这里硬性拦住，调用方写错也不会污染面板。
            return;
        }
        Counter.builder(ERROR_METRIC)
                .tag("fault", fault.name().toLowerCase(Locale.ROOT))
                .tag("uri", sanitizeUri(uri))
                .register(registry)
                .increment();
        if (msgKey != null && I18N_KEY_PATTERN.matcher(msgKey).matches()) {
            registry.counter(BUSINESS_REASON_METRIC, "key", msgKey).increment();
        }
        if (isTrackableCode(code)) {
            businessCounters.computeIfAbsent(code,
                    c -> Counter.builder(BUSINESS_ERROR_METRIC).tag("code", c).register(registry)).increment();
        }
    }

    /** 记一次 i18n 文案缺失：文案 key 查不到配置，出口已退回 key 本身。 */
    public void recordMissingI18nKey(String key) {
        if (registry == null || key == null || key.isBlank()) {
            return;
        }
        if (!I18N_KEY_PATTERN.matcher(key).matches()) {
            // 动态拼出来的 key 不配当维度：只留一次告警，不建 series
            warnOnce(warnedKeys, "i18n key 不参与指标统计（超长或含非法字符）: " + key);
            return;
        }
        i18nMissingCounters.computeIfAbsent(key,
                k -> Counter.builder(I18N_MISSING_METRIC).tag("key", k).register(registry)).increment();
    }

    /**
     * 码值能不能当维度用：形态合法 + 不是通用兜底码。
     * <p>
     * 兜底码（400 / 400001 / 500）人人都在用，进维度只会让 TopN 全是垃圾值；形态不合法的码
     * （拼错、拼了 id、动态生成）会打爆基数。
     */
    private boolean isTrackableCode(@Nullable String code) {
        if (code == null || code.isBlank() || !CODE_PATTERN.matcher(code).matches()) {
            if (code != null && !code.isBlank()) {
                warnOnce(warnedCodes, "业务码不参与指标统计（要求 1~8 位数字）: " + code);
            }
            return false;
        }
        // 兜底码归码表管：P2 删 Result 码常量时这里不用跟着改
        return !GenericErrorCode.PARAM_INVALID.code().equals(code)
                && !GenericErrorCode.BUSINESS_FAILED.code().equals(code)
                && !GenericErrorCode.INTERNAL_ERROR.code().equals(code);
    }

    private static String sanitizeUri(@Nullable String uri) {
        if (uri == null || uri.isBlank()) {
            return UNMAPPED_URI;
        }
        return uri.length() > MAX_URI_LENGTH ? uri.substring(0, MAX_URI_LENGTH) : uri;
    }

    /** 同一个非法值只 warn 一次：出问题的是「有人拼了动态值」，不是「每个请求」 */
    private static void warnOnce(Set<String> warned, String message) {
        if (warned.size() < 100 && warned.add(message)) {
            log.warn(message);
        }
    }
}

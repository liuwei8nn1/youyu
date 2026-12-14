package com.youyu.framework.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 只统计「HTTP 200 掩盖的业务失败」，不重复记 HTTP 层已有的信息。
 * <p>
 * <b>指标分工（每个问题只认一个来源，避免同一个错误被数好几次）</b>
 * <ul>
 *   <li>入口 4xx/5xx 率、入口耗时 → 网关 {@code http_server_requests{application="gateway-service"}}。
 *       一次请求在网关和后端各产生一条 series，<b>跨 application 不要相加</b>；</li>
 *   <li>单个服务自身的错误与耗时 → 该服务的 {@code http_server_requests}，只用于下钻，不求和；</li>
 *   <li>限流 / 熔断 / 系统保护 → {@code youyu_sentinel_block_total}
 *       （限流已是真实 429，但状态码不区分 flow/param_flow/degrade，authority 还是 403）；</li>
 *   <li>token 续期基线 → {@code gateway_auth_failures_total{reason}}；</li>
 *   <li>业务规则失败明细 → {@code youyu_api_business_errors_total{code}}；</li>
 *   <li>参数错误、领域拒绝（HTTP 200 + body code）→ 本类的 {@code youyu.api.errors{type}}；</li>
 *   <li>i18n 文案缺失 → {@code youyu.i18n.missing{key}}（文案已降级成通用提示，靠它找出漏配的 key）。</li>
 * </ul>
 * 所以这里只有两个 type：
 * <ul>
 *   <li>{@link #VALIDATION}：仍保持 HTTP 200 + body code 400 的 {@code IllegalArgumentException / ValidateException}。
 *       {@code @Valid} 失败 / 缺参 / 类型不匹配 / 请求体解析失败已提升为真实 HTTP 400，
 *       改由 {@code http_server_requests} 的 4xx 覆盖，不再记进本指标（避免一错两曲线）；
 *       这里只兜 Http 200 掩盖的那些，价值是「某次发布后断言错误陡增」= 前后端契约被改坏；</li>
 *   <li>{@link #DOMAIN}：{@code DomainException} 总量（含没写业务码的默认 400）。
 *       要看具体哪条规则失败再看 {@code youyu_api_business_errors_total{code}}，
 *       两者是「总量 / 下钻」关系，不要相加。</li>
 * </ul>
 * 其余场景（401 / 403 / 404 / 405 / 415 / 429 / 5xx）都有真实 HTTP 状态码，不再单独记一份，
 * 否则大盘上同一个错误会出现三条曲线。
 * <p>
 * 按 [指标埋点规范] §四形态一 / §六 落地：可枚举的 type 在构造时一次性注册成固定对象，
 * 运行期只做一次 map 查找；拿不到 {@link MeterRegistry}（没装 Actuator）时整体 no-op，不影响启动。
 */
public class ApiErrorMetrics {

    public static final String ERROR_METRIC = "youyu.api.errors";
    public static final String BUSINESS_ERROR_METRIC = "youyu.api.business.errors";
    public static final String I18N_MISSING_METRIC = "youyu.i18n.missing";

    /** 参数校验类错误（HTTP 200 + body code 400） */
    public static final String VALIDATION = "validation";
    /** 领域拒绝（HTTP 200 + body code，含默认 400；429/401/403 这类有真实状态码的不计入） */
    public static final String DOMAIN = "domain";

    /** 场景枚举：只有 HTTP 层看不见的两类 */
    public static final List<String> SCENES = List.of(VALIDATION, DOMAIN);

    private final @Nullable MeterRegistry registry;

    /** 场景 Counter：构造时预注册，运行期只读 */
    private final Map<String, Counter> typeCounters = new ConcurrentHashMap<>(SCENES.size() * 2);

    /** 业务码 Counter：码值来自代码常量，数量有限但编译期不可枚举，按需 cached */
    private final Map<String, Counter> businessCounters = new ConcurrentHashMap<>();

    /** i18n 缺失 Counter：key 来自 DTO 注解 / 常量类，数量有限，按需 cached */
    private final Map<String, Counter> i18nMissingCounters = new ConcurrentHashMap<>();

    public ApiErrorMetrics(ObjectProvider<MeterRegistry> registryProvider) {
        this.registry = registryProvider.getIfAvailable();
        if (this.registry == null) {
            return;
        }
        for (String scene : SCENES) {
            typeCounters.put(scene, newTypeCounter(scene));
        }
    }

    /**
     * 记一次场景错误。
     *
     * @param type 场景名，用本类常量；未登记的值也会落一条 series，便于发现漏登记的拼写
     */
    public void record(String type) {
        if (registry == null || type == null) {
            return;
        }
        typeCounters.computeIfAbsent(type, this::newTypeCounter).increment();
    }

    /**
     * 记一次业务码错误（只有显式指定业务码的 {@code DomainException} 才应调用，通用 400/500 不记）。
     */
    public void recordBusiness(String code) {
        if (registry == null) {
            return;
        }
        String tag = (code == null || code.isBlank()) ? "unknown" : code;
        businessCounters.computeIfAbsent(tag,
                t -> Counter.builder(BUSINESS_ERROR_METRIC).tag("code", t).register(registry)).increment();
    }

    /**
     * 记一次 i18n 文案缺失：key 形态的提示查不到配置，已降级成通用文案。
     * <p>
     * 这类问题只会留下一条 warn 日志，线上根本没人翻；用 key 做标签后，
     * 「某次发布漏了英文文案」能直接从曲线上定位到具体是哪条。
     */
    public void recordMissingI18nKey(String key) {
        if (registry == null || key == null || key.isBlank()) {
            return;
        }
        i18nMissingCounters.computeIfAbsent(key,
                k -> Counter.builder(I18N_MISSING_METRIC).tag("key", k).register(registry)).increment();
    }

    private Counter newTypeCounter(String type) {
        return Counter.builder(ERROR_METRIC).tag("type", type).register(registry);
    }
}

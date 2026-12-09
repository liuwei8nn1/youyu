package com.youyu.framework.metrics;

import com.alibaba.csp.sentinel.metric.extension.MetricExtension;
import com.alibaba.csp.sentinel.metric.extension.MetricExtensionProvider;
import com.alibaba.csp.sentinel.slots.block.BlockException;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.Nullable;
import lombok.extern.slf4j.Slf4j;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sentinel 拦截指标扩展
 * <p>
 * 通过 Sentinel 自带的 {@link MetricExtension} SPI 接入，一处注册覆盖全部拦截点
 * （网关限流过滤器、Sentinel Gateway 路由规则、业务接口的流控/熔断/热点/授权规则），
 * 不需要在每个 catch (BlockException) 里手写 Counter。
 * <p>
 * 指标口径（Prometheus 名）：{@code youyu_sentinel_block_total{resource,type}}。
 * <ul>
 *   <li>{@code resource} — Sentinel 资源名，如 {@code global_ip_limit}、{@code user_rate_limit}、接口路径；</li>
 *   <li>{@code type} — 拦截类型（flow / param_flow / degrade / system / authority），
 *       由异常类型归一化得到；不用回调的第三个参数，Sentinel 1.8.x 实际传的是 origin（调用方来源）而非规则类型。</li>
 * </ul>
 * 注册时机：{@link MetricExtensionProvider} 的静态列表在类初始化时由 SPI 加载（本项目没有
 * {@code META-INF/services} 里的实现，列表为空），随后由本类构造器追加。
 * Sentinel 的 {@code MetricEntryCallback} 在 {@code SphU.entry} 时回调扩展，
 * 因此容器启动后产生的拦截都会被统计。
 */
@Slf4j
public class SentinelMetricsExtension implements MetricExtension {

    /** Counter 名，Prometheus 暴露为 youyu_sentinel_block_total */
    static final String BLOCK_COUNTER = "youyu.sentinel.block";

    private final MeterRegistry registry;
    /** resource + type 的组合在运行期有限，缓存 Counter 避免每次拦截都走一遍注册表查找 */
    private final Map<BlockKey, Counter> blockCounters = new ConcurrentHashMap<>();

    public SentinelMetricsExtension(@Nullable MeterRegistry registry) {
        this.registry = registry;
        if (registry == null) {
            log.debug("[sentinel-metrics] 未装配 MeterRegistry，跳过 Sentinel 拦截指标");
            return;
        }
        MetricExtensionProvider.addMetricExtension(this);
        log.info("[sentinel-metrics] Sentinel 拦截指标扩展已注册，指标名 {}", BLOCK_COUNTER);
    }

    @Override
    public void addBlock(String resource, int count, String blockType, BlockException ex, Object... args) {
        if (registry == null) {
            return;
        }
        String type = resolveType(ex);
        blockCounters.computeIfAbsent(new BlockKey(resource, type), key -> Counter.builder(BLOCK_COUNTER)
                        .description("Sentinel 规则拦截次数（按资源与拦截类型）")
                        .tag("resource", key.resource())
                        .tag("type", key.type())
                        .register(registry))
                .increment(count);
    }

    /** 按异常类型归一化拦截类型；ParamFlowException 在可选模块里，用类名判断避免硬依赖 */
    private static String resolveType(BlockException ex) {
        if (ex == null) {
            return "unknown";
        }
        return switch (ex.getClass().getSimpleName()) {
            case "FlowException" -> "flow";
            case "ParamFlowException" -> "param_flow";
            case "DegradeException" -> "degrade";
            case "SystemBlockException" -> "system";
            case "AuthorityException" -> "authority";
            default -> ex.getClass().getSimpleName();
        };
    }

    // ===== 以下回调不采集：addPass 每个放行请求都会触发，必须保持空实现 =====

    @Override
    public void addPass(String resource, int n, Object... args) {
    }

    @Override
    public void addSuccess(String resource, int n, Object... args) {
    }

    @Override
    public void addException(String resource, int n, Throwable throwable) {
    }

    @Override
    public void addRt(String resource, long rt, Object... args) {
    }

    @Override
    public void increaseThreadNum(String resource, Object... args) {
    }

    @Override
    public void decreaseThreadNum(String resource, Object... args) {
    }

    private record BlockKey(String resource, String type) {
    }
}

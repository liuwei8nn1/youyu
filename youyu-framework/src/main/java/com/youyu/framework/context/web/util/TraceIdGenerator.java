package com.youyu.framework.context.web.util;

import java.util.function.Supplier;

import com.youyu.framework.context.UserContextHolder;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.logging.log4j.ThreadContext;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * TraceId 生成和提取工具类
 * <p>
 * TraceId 采用 rootTraceId-spanId 格式，与开源链路追踪工具（Zipkin/SkyWalking）一致：
 * <ul>
 *   <li>rootTraceId：全链路唯一标识，由网关首先生成，通过 X-Trace-Id 请求头传递</li>
 *   <li>spanId：服务内唯一标识，由每个服务自行生成，拼接到 root 后面</li>
 * </ul>
 * <p>
 * 查询方式：
 * <ul>
 *   <li>rootTraceId 前缀匹配 → 查询全链路日志</li>
 *   <li>完整 rootTraceId-spanId → 精确定位到某个服务的某次请求</li>
 * </ul>
 * <p>
 * X-Trace-Id 请求头只传递 rootTraceId（不含 spanId），
 * 每个服务自行生成 spanId 并拼接到 MDC 中用于日志输出。
 */
public class TraceIdGenerator {

    public static final String TRACE_ID = "TraceId";

    public static final String TRACE_ID_HEADER = "X-Trace-Id";

    public static final String ROOT_TRACE_ID = "RootTraceId";

    private static final String SEPARATOR = "-";

    private static final int SPAN_ID_LENGTH = 8;

    /**
     * 生成根 TraceId（全链路唯一标识）
     * <p>
     * 格式：UUID 去掉横杠，32位十六进制字符串
     *
     * @return 新生成的根 TraceId
     */
    @NonNull
    public static String generateRoot() {
        return java.util.UUID.randomUUID().toString().replace("-", "");
    }

    /**
     * 生成新的 TraceId（等同于 generateRoot，兼容旧代码）
     */
    @NonNull
    public static String generate() {
        return generateRoot();
    }

    /**
     * 生成 SpanId（服务内唯一标识）
     * <p>
     * 格式：8位短 UUID
     *
     * @return 新生成的 SpanId
     */
    @NonNull
    public static String generateSpanId() {
        return java.util.UUID.randomUUID().toString().replace("-", "").substring(0, SPAN_ID_LENGTH);
    }

    /**
     * 拼接 root 和 spanId 为完整 TraceId
     *
     * @param root   根 TraceId
     * @param spanId 服务内 SpanId
     * @return root-spanId 格式的完整 TraceId
     */
    @NonNull
    public static String compose(@NonNull String root, @NonNull String spanId) {
        return root + SEPARATOR + spanId;
    }

    /**
     * 从完整 TraceId 中提取根 TraceId
     * <p>
     * 规则：取第一个 "-" 之前的部分。如果无 "-"，整个即为 root。
     *
     * @param fullTraceId 完整 TraceId（可能是 root 或 root-spanId）
     * @return 根 TraceId，null 输入返回 null
     */
    @Nullable
    public static String parseRoot(@Nullable String fullTraceId) {
        if (fullTraceId == null || fullTraceId.isEmpty()) {
            return null;
        }
        int idx = fullTraceId.indexOf(SEPARATOR);
        if (idx <= 0) {
            return fullTraceId;
        }
        return fullTraceId.substring(0, idx);
    }

    /**
     * 从请求中获取或生成 TraceId
     * <p>
     * 如果请求头中包含 X-Trace-Id，则直接返回；
     * 否则生成一个新的 TraceId
     *
     * @param request HTTP 请求
     * @return TraceId（永远不会为 null）
     */
    @NonNull
    public static String generateOrGet(@Nullable HttpServletRequest request) {
        if (request != null) {
            String traceId = request.getHeader(TRACE_ID_HEADER);
            if (traceId != null && !traceId.isEmpty()) {
                return traceId;
            }
        }
        return generateRoot();
    }

    @Nullable
    public static String getTraceId(@Nullable HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String traceId = request.getHeader(TRACE_ID_HEADER);
        if (traceId != null && !traceId.isEmpty()) {
            return traceId;
        }
        return null;
    }

    /**
     * 验证 TraceId 是否有效
     *
     * @param traceId 待验证的 TraceId
     * @return 是否有效
     */
    public static boolean isValid(@Nullable String traceId) {
        return traceId != null && !traceId.isEmpty();
    }

    /**
     * 获取当前 TraceId
     * 优先级：MDC > UserContextHolder
     */
    public static String getCurrentTraceIdOrGenerate(Supplier<String> traceIdSupplier) {
        String currentTraceId = getCurrentTraceId();
        return currentTraceId != null ? currentTraceId : traceIdSupplier.get();
    }

    /**
     * 获取当前 TraceId
     * 优先级：MDC > UserContextHolder
     */
    public static String getCurrentTraceIdOrGenerate() {
        String currentTraceId = getCurrentTraceId();
        return currentTraceId != null ? currentTraceId : TraceIdGenerator.generateRoot();
    }

    @Nullable
    public static String getCurrentTraceId() {
        String traceId = ThreadContext.get(TraceIdGenerator.TRACE_ID);
        if (traceId != null && !traceId.isEmpty()) {
            return traceId;
        }
        traceId = UserContextHolder.getTraceId();
        if (traceId != null && !traceId.isEmpty()) {
            return traceId;
        }
        return null;
    }

}
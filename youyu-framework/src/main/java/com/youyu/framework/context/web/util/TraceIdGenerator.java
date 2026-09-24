package com.youyu.framework.context.web.util;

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
 *   <li>rootTraceId：全链路唯一标识，由网关首先生成，通过 Yy-RootTrace-Id 请求头传递</li>
 *   <li>spanId：服务内唯一标识，由每个服务自行生成，拼接到 root 后面</li>
 * </ul>
 * <p>
 * 查询方式：
 * <ul>
 *   <li>rootTraceId 前缀匹配 → 查询全链路日志</li>
 *   <li>完整 rootTraceId-spanId → 精确定位到某个服务的某次请求</li>
 * </ul>
 * <p>
 * Yy-RootTrace-Id 请求头只传递 rootTraceId（不含 spanId），
 * 每个服务自行生成 spanId 并拼接到 MDC 中用于日志输出。
 */
public class TraceIdGenerator {

    public static final String TRACE_ID = "TraceId";

    public static final String ROOT_TRACE_ID_HEADER = "Yy-RootTrace-Id";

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
    public static String generateRootTraceId() {
        return java.util.UUID.randomUUID().toString().replace("-", "");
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
     * 拼接 rootTraceId 和 spanId 为完整 TraceId（rootTraceId-spanId）
     *
     * @param rootTraceId 根 TraceId
     * @param spanId      服务内 SpanId
     * @return rootTraceId-spanId 格式的完整 TraceId
     */
    @NonNull
    public static String composeFullTraceId(@NonNull String rootTraceId, @NonNull String spanId) {
        return rootTraceId + SEPARATOR + spanId;
    }

    /**
     * 从完整 TraceId 中提取根 TraceId
     * <p>
     * 规则：取第一个 "-" 之前的部分。如果无 "-"，整个即为 rootTraceId。
     * 此方法支持反复调用（如 "root-s1-s2" → "root"），防御性处理多次拼接的场景。
     *
     * @param fullTraceId 完整 TraceId（可能是 rootTraceId 或 rootTraceId-spanId-spanId...）
     * @return 根 TraceId
     */
    @NonNull
    public static String parseRootTraceId(@NonNull String fullTraceId) {
        int idx = fullTraceId.indexOf(SEPARATOR);
        if (idx <= 0) {
            return fullTraceId;
        }
        return fullTraceId.substring(0, idx);
    }

    /**
     * 生成由 rootTraceId 和 spanId 组成的完整 TraceId
     * <p>
     * 如果请求头中的 Yy-RootTrace-Id 已经是 rootTraceId-spanId 格式，先解析出 rootTraceId，
     * 再拼接新的 spanId。防御性处理多次拼接的场景。
     *
     * @param request HTTP 请求
     * @return rootTraceId-spanId 格式的完整 TraceId（永远不会为 null）
     */
    @NonNull
    public static String generateFullTraceId(@Nullable HttpServletRequest request) {
        String rootTraceId = null;
        if (request != null) {
            String headerValue = request.getHeader(ROOT_TRACE_ID_HEADER);
            if (headerValue != null && !headerValue.isEmpty()) {
                rootTraceId = parseRootTraceId(headerValue);
            }
        }
        if (rootTraceId == null) {
            rootTraceId = generateRootTraceId();
        }
        return composeFullTraceId(rootTraceId, generateSpanId());
    }

    /**
     * 从请求头中获取根 TraceId
     * <p>
     * 如果请求头中的 Yy-RootTrace-Id 已经是 rootTraceId-spanId 格式，先解析出 rootTraceId。
     *
     * @param request HTTP 请求
     * @return 根 TraceId，不存在则返回 null
     */
    @Nullable
    public static String getRootTraceIdFromRequest(@Nullable HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String headerValue = request.getHeader(ROOT_TRACE_ID_HEADER);
        if (headerValue == null || headerValue.isEmpty()) {
            return null;
        }
        return parseRootTraceId(headerValue);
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
     * 获取当前完整 TraceId（rootTraceId-spanId 格式），不存在则生成
     * <p>
     * 优先级：MDC > UserContextHolder
     *
     * @return rootTraceId-spanId 格式的完整 TraceId
     */
    public static String getCurrentFullTraceIdOrGenerate() {
        String current = getCurrentFullTraceId();
        return current != null ? current : composeFullTraceId(generateRootTraceId(), generateSpanId());
    }

    /**
     * 获取当前根 TraceId，不存在则生成
     * <p>
     * 先从 MDC 取完整 TraceId 解析 root，再尝试 UserContextHolder
     *
     * @return 根 TraceId
     */
    @NonNull
    public static String getCurrentRootTraceIdOrGenerate() {
        String fullTraceId = getCurrentFullTraceId();
        if (fullTraceId != null) {
            return parseRootTraceId(fullTraceId);
        }
        String traceIdFromHolder = UserContextHolder.getTraceId();
        if (traceIdFromHolder != null && !traceIdFromHolder.isEmpty()) {
            return parseRootTraceId(traceIdFromHolder);
        }
        return generateRootTraceId();
    }

    /**
     * 获取当前线程的完整 TraceId（rootTraceId-spanId 格式）
     * <p>
     * 优先级：MDC > UserContextHolder
     *
     * @return 完整 TraceId，不存在则返回 null
     */
    @Nullable
    public static String getCurrentFullTraceId() {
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
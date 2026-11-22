package com.youyu.framework.context.web.util;

import jakarta.servlet.http.HttpServletRequest;
import org.apache.logging.log4j.ThreadContext;
import org.jspecify.annotations.*;

/**
 * TraceId 生成和提取工具类
 * <p>
 * TraceId 采用 rootTraceId-spanId 格式，与开源链路追踪工具（Zipkin/SkyWalking）一致：
 * <ul>
 *   <li>rootTraceId：全链路唯一标识，由网关首先生成，通过 YY-RootTrace-Id 请求头传递</li>
 *   <li>spanId：服务内唯一标识，由每个服务自行生成，拼接到 root 后面</li>
 * </ul>
 * <p>
 * 查询方式：
 * <ul>
 *   <li>rootTraceId 前缀匹配 → 查询全链路日志</li>
 *   <li>完整 rootTraceId-spanId → 精确定位到某个服务的某次请求</li>
 * </ul>
 * <p>
 * YY-RootTrace-Id 请求头只传递 rootTraceId（不含 spanId），
 * 每个服务自行生成 spanId 并拼接到 MDC 中用于日志输出。
 */
public class TraceIdGenerator {

    /** Log4j2 MDC 中存储完整 TraceId 的 key */
    public static final String TRACE_ID = "TraceId";

    /** 跨服务传递根 TraceId 的请求头 */
    public static final String ROOT_TRACE_ID_HEADER = "YY-RootTrace-Id";

    /** 根 TraceId 在上下文属性中的 key */
    public static final String ROOT_TRACE_ID = "RootTraceId";

    /** rootTraceId 与 spanId 之间的分隔符 */
    private static final String SEPARATOR = "-";

    /** SpanId 截取长度（短 UUID 前 8 位） */
    private static final int SPAN_ID_LENGTH = 8;

    /**
     * 生成根 TraceId（全链路唯一标识）
     * <p>
     * 格式：UUID 去掉横杠，32位十六进制字符串
     *
     * @return 新生成的根 TraceId
     */
    @NonNull
    public static String genRootTraceId() {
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
    public static String genSpanId() {
        return java.util.UUID.randomUUID().toString().replace("-", "").substring(0, SPAN_ID_LENGTH);
    }

    /**
     * 拼接 rootTraceId 和 spanId 为完整 TraceId（rootTraceId-spanId）
     *
     * @param rootTraceId 根 TraceId
     * @param spanId      服务内 SpanId
     * @return rootTraceId-spanId 格式的完整 TraceId
     */
    @NullMarked
    public static String composeFullTraceId(String rootTraceId, String spanId) {
        return rootTraceId + SEPARATOR + spanId;
    }

    /**
     * 基于已有的根 TraceId 生成完整 TraceId（rootTraceId-新spanId）
     * <p>
     * 用于已知 rootTraceId、只需生成本服务 spanId 的场景
     *
     * @param rootTraceId 根 TraceId
     * @return rootTraceId-spanId 格式的完整 TraceId
     */
    public static String genFullTraceId(String rootTraceId) {
        return rootTraceId + SEPARATOR + genSpanId();
    }

    /**
     * 从完整 TraceId 中解析出根 TraceId
     * <p>
     * 规则：取第一个 "-" 之前的部分。如果无 "-"，整个即为 rootTraceId。
     * 支持防御性处理多次拼接的场景（如 "root-s1-s2" → "root"）。
     *
     * @param fullTraceId 完整 TraceId（可能是 rootTraceId 或 rootTraceId-spanId-spanId...）
     * @return 根 TraceId
     */
    @NullMarked
    public static String parseRootTraceId(String fullTraceId) {
        int idx = fullTraceId.indexOf(SEPARATOR);
        if (idx <= 0) {
            return fullTraceId;
        }
        return fullTraceId.substring(0, idx);
    }

    /**
     * 从请求头生成完整 TraceId（rootTraceId-spanId）
     * <p>
     * 优先从 YY-RootTrace-Id 请求头获取根 TraceId；如果没有则新生成一个。
     * 然后拼接本服务的 spanId。
     *
     * @param request HTTP 请求
     * @return rootTraceId-spanId 格式的完整 TraceId（永远不会为 null）
     */
    @NullMarked
    public static String genFullTraceId(HttpServletRequest request) {
        String rootTraceId = null;
        String headerValue = request.getHeader(ROOT_TRACE_ID_HEADER);
        if (headerValue != null && !headerValue.isEmpty()) {
            rootTraceId = parseRootTraceId(headerValue);
        }
        if (rootTraceId == null) {
            rootTraceId = genRootTraceId();
        }
        return composeFullTraceId(rootTraceId, genSpanId());
    }

    /**
     * 从请求头中获取根 TraceId
     *
     * @param request HTTP 请求
     * @return 根 TraceId，不存在则返回 null
     */
    @Nullable
    public static String getRootTraceId(@Nullable HttpServletRequest request) {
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
     * 获取当前根 TraceId，不存在则生成一个新的
     * <p>
     * 优先从 MDC 中解析（当前完整 TraceId 里的 root 部分），
     * 如果 MDC 也没有则新生成根 TraceId。
     *
     * @return 根 TraceId（永远不会为 null）
     */
    @NonNull
    public static String getCurRootTraceIdOrGen() {
        String fullTraceId = getCurFullTraceId();
        if (fullTraceId != null) {
            return parseRootTraceId(fullTraceId);
        }
        return genRootTraceId();
    }

    /**
     * 获取当前线程的完整 TraceId（rootTraceId-spanId 格式）
     * <p>
     * 数据来源：Log4j2 MDC（由 GlobalLogFilter / Trace 拦截器写入）。
     * 如果 MDC 中没有，说明可能不在请求处理线程里（如异步线程、定时任务）。
     *
     * @return 完整 TraceId，不存在则返回 null
     */
    @Nullable
    public static String getCurFullTraceId() {
        String traceId = ThreadContext.get(TraceIdGenerator.TRACE_ID);
        if (traceId != null && !traceId.isEmpty()) {
            return traceId;
        }
        return null;
    }

}
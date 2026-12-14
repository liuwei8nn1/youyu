package com.youyu.common.model;

import java.io.Serial;
import java.io.Serializable;
import java.util.function.Supplier;

import lombok.*;
import lombok.experimental.Accessors;
import org.slf4j.MDC;

/**
 * 统一响应结果
 *
 * @param <T> 数据类型
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Accessors(chain = true)
public class Result<T> implements Serializable {

    /** Log4j2/SLF4J MDC 中存储完整 TraceId（rootTraceId-spanId）的 key */
    private static final String TRACE_ID_MDC_KEY = "TraceId";

    /** rootTraceId 与 spanId 之间的分隔符（与 {@code TraceIdGenerator.SEPARATOR} 保持一致） */
    private static final char TRACE_ID_SEPARATOR = '-';

    public static Supplier<String> successMsgSupplier = () -> "操作成功";

    @Serial
    private static final long serialVersionUID = 1L;
    public static final String SUCCESS = "200";
    public static final String ERROR = "500";
    /**
     * 通用业务失败
     * <p>
     * {@link #error(String)} 的默认码：业务规则/条件不满足时使用，HTTP 200 + body 该码返回，
     * 不提升为 HTTP 4xx/5xx，避免污染错误率；与 {@link #ERROR}（未预期兜底异常，HTTP 500）严格区分。
     * <p>
     * <b>HTTP 状态由异常类型决定，不由这里的码值决定</b>：同样的 400001 如果放进
     * {@code ClientFaultException} 就是真实 400。不要把本类的常量当协议开关用。
     */
    public static final String BUSINESS_ERROR = "400001";
    public static final String TOO_MANY_REQUESTS = "429";
    /**
     * 并发更新冲突（乐观锁版本不匹配）
     * <p>
     * 归在「业务规则不满足」一类，保持 HTTP 200：它不是服务端故障，也不代表系统在出错，
     * 前端据该码提示「数据已被他人更新，请刷新后重试」并保留表单内容。
     * 提升成 HTTP 409 会让正常的并发拒绝污染 4xx 错误率与告警面板。
     */
    public static final String CONFLICT = "409001";
    /**
     * 参数错误
     */
    public static final String BAD_REQUEST = "400";
    /**
     * 未授权
     */
    public static final String UNAUTHORIZED = "401001";
    /**
     * Access Token 过期
     * <p>
     * 预期内的会话续期（每 15 分钟一次），用 HTTP 200 + 该码返回，不计入 4xx 错误率；
     * 前端据此静默调用刷新接口并重放原请求。
     */
    public static final String AUTH_ACCESS_TOKEN_EXPIRED = "401002";
    /**
     * Refresh Token 过期
     * <p>
     * 长期会话自然结束（老用户隔很久回来），用 HTTP 200 + 该码返回；
     * 前端据此清理本地会话并跳转登录页，不计入 5xx。
     */
    public static final String AUTH_REFRESH_TOKEN_EXPIRED = "401003";
    /**
     * 禁止访问响应
     */
    public static final String FORBIDDEN = "403001";
    /**
     * 权限不足
     */
    public static final String PERMISSION_DENIED = "403002";
    /**
     * 必须先修改密码（首次登录 / 管理员重置后）
     * <p>
     * 单独一个码是为了让前端能精确分支：只跳改密页，而不是笼统按 403 弹「权限不足」。
     */
    public static final String MUST_CHANGE_PASSWORD = "403003";
    /**
     * 网关接口签名失败
     * <p>
     * 非数字业务码，仅网关 {@code ApiSignatureFilter} 使用：前端据此区分「签名/时钟偏差」，
     * 校正服务器时间后重签一次。为避免两端各写一份字面量，常量放这里统一维护。
     */
    public static final String SIGN_ERROR = "SIGN_ERROR";
    /** 响应码 */
    private String code;
    /** 响应消息 */
    private String message;
    /** 响应数据 */
    private T data;
    /** 预留扩展字段 */
    private Object ext;
    /** 根链路 TraceId（懒加载：未手动设置时从 MDC 自动取） */
    private String rootTraceId;

    /**
     * 成功响应（无数据）
     */
    public static <T> Result<T> success() {
        return Result.<T>builder()
                .code(SUCCESS)
                .message(successMsgSupplier.get())
                .build();
    }

    /**
     * 成功响应（带数据）
     */
    public static <T> Result<T> success(T data) {
        return Result.<T>builder()
                .code(SUCCESS)
                .message(successMsgSupplier.get())
                .data(data)
                .build();
    }

    /**
     * 成功响应（自定义消息）
     */
    public static <T> Result<T> success(String message, T data) {
        return Result.<T>builder()
                .code(SUCCESS)
                .message(message)
                .data(data)
                .build();
    }

    /**
     * 失败响应
     */
    public static <T> Result<T> error(String message) {
        return Result.<T>builder()
                .code(BUSINESS_ERROR)
                .message(message)
                .build();
    }

    /**
     * 失败响应（自定义错误码）
     */
    public static <T> Result<T> error(String code, String message) {
        return Result.<T>builder()
                .code(code)
                .message(message)
                .build();
    }

    /**
     * 失败响应（手动指定根 TraceId，一般不需要，懒加载 getter 会自动从 MDC 取）
     */
    public static <T> Result<T> error(String code, String message, String rootTraceId) {
        return Result.<T>builder()
                .code(code)
                .message(message)
                .rootTraceId(rootTraceId)
                .build();
    }

    public static <T> Result<T> status(String status, String message) {
        return Result.<T>builder()
                .code(status)
                .message(message)
                .build();
    }

    /**
     * 自定义状态响应（手动指定根 TraceId，一般不需要，懒加载 getter 会自动从 MDC 取）
     */
    public static <T> Result<T> status(String status, String message, String rootTraceId) {
        return Result.<T>builder()
                .code(status)
                .message(message)
                .rootTraceId(rootTraceId)
                .build();
    }

    /**
     * 判断是否成功
     */
    public boolean isSuccess() {
        return this.code != null && this.code.equals(SUCCESS);
    }

    /**
     * 获取根链路 TraceId（懒加载）
     * <p>
     * 优先级：手动 setRootTraceId 或 builder 传入的值 > 从 SLF4J MDC 自动获取。
     * MDC 中存储的是完整 TraceId（rootTraceId-spanId 格式），此处自动解析出 rootTraceId 返回。
     * <p>
     * 这样做的好处：
     * <ul>
     *   <li>正常业务代码无需关心 traceId 赋值，序列化时（Jackson/FastJSON）自动带出</li>
     *   <li>异常处理器等场景仍可手动 set，手动值优先</li>
     *   <li>与 GlobalLogFilter 写入 MDC 的数据同源，正常/异常两条链路格式统一</li>
     * </ul>
     *
     * @return 根 TraceId，若 MDC 为空则返回 null（可能发生在非请求线程，如定时任务）
     */
    public String getRootTraceId() {
        if (this.rootTraceId != null) {
            return this.rootTraceId;
        }
        String fullTraceId = MDC.get(TRACE_ID_MDC_KEY);
        if (fullTraceId == null || fullTraceId.isEmpty()) {
            return null;
        }
        int idx = fullTraceId.indexOf(TRACE_ID_SEPARATOR);
        return idx > 0 ? fullTraceId.substring(0, idx) : fullTraceId;
    }

}
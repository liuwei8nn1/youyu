package com.youyu.framework.context.web.handler;

import java.util.List;

import com.alibaba.csp.sentinel.slots.block.BlockException;
import com.alibaba.csp.sentinel.slots.block.authority.AuthorityException;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeException;
import com.alibaba.csp.sentinel.slots.block.flow.FlowException;
import com.alibaba.csp.sentinel.slots.block.flow.param.ParamFlowException;
import com.alibaba.csp.sentinel.slots.system.SystemBlockException;
import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.exception.ErrorCode;
import com.youyu.common.exception.GenericErrorCode;
import com.youyu.common.exception.YouyuException;
import com.youyu.common.i18n.I18N;
import com.youyu.common.model.Result;
import com.youyu.framework.metrics.ApiErrorMetrics;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.ValidationException;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.validation.ObjectError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 全局异常处理器：<b>一个入口、一次文案解析、一次指标记录</b>。
 * <p>
 * 三件事全在这里做，别的地方不许做：
 * <ol>
 *   <li><b>解析文案</b>：异常里只有 i18n key，这里 {@link I18N#resolve} 一次。
 *       业务代码不再 {@code I18N.msg(...)} 后塞进异常 —— 那样文案会在抛出线程的 Locale 下被定型，
 *       MQ / 定时任务线程里永远拿到默认语言，日志里也全是译文、无法聚合。</li>
 *   <li><b>映射协议</b>：由码表的 {@link ErrorCode#httpStatus()} 决定（未显式声明时跟随
 *       {@link com.youyu.common.exception.Fault} 的默认值），异常类构造时还会校验码的 fault 与自身匹配
 *       （{@code AuthFailException} 只能抛 {@code UNAUTHORIZED} 的码）。不再有「按业务码字符串查白名单」，
 *       同一个码不会在 A 服务是 200、B 服务是 400；也<b>不再</b>按异常子类二次判断（401/403 已拆成两个 Fault）。</li>
 *   <li><b>记指标</b>：只在 HTTP 状态码表达不了时才记（{@code BUSINESS} + 200），
 *       其余交给 {@code http_server_requests}，避免同一个错误两条曲线。</li>
 * </ol>
 * <b>协议口径</b>
 * <ul>
 *   <li>{@code CLIENT}（{@code AssertParam} / 表单校验）→ <b>400</b>，与 Spring 自身的绑定类 400 同一口径；</li>
 *   <li>{@code BUSINESS}（{@code AssertBusiness}，库存不足 / 状态不允许 / 并发冲突）→ <b>200 + 业务码</b>，
 *       业务拒绝是正常流量，不进 4xx 面板、不进告警；</li>
 *   <li>{@code UNAUTHORIZED} → 401，{@code FORBIDDEN} → 403，{@code RATE_LIMIT} → 429，未预期异常 → 500。</li>
 * </ul>
 * {@code IllegalArgumentException} 不再是「参数错误」：JDK 里它表示「调用这个方法的那段代码传错了参数」，
 * 是编程错误，落到兜底 500。面向用户的入参校验一律走 {@code AssertParam}。
 * <p>
 * traceId 由 {@code Result#getRootTraceId()} 从 MDC 懒加载，这里不手动设置。
 */
@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    /** 解包异常链的最大深度：Hibernate / Spring 的包装通常 1~3 层，8 层足够且防止自引用成环 */
    private static final int MAX_CAUSE_DEPTH = 8;

    @Resource
    private ApiErrorMetrics apiErrorMetrics;

    // ==================== 统一失败模型 ====================

    /**
     * 所有业务失败的唯一入口：{@code ClientFaultException} / {@code BusinessFaultException} /
     * {@code RateLimitException} / {@code AuthFailException} / {@code PermissionException} 都走这里。
     */
    @ExceptionHandler(YouyuException.class)
    public Result<Object> handleYouyu(YouyuException ex, HttpServletRequest request, HttpServletResponse response) {
        return render(ex, request, response);
    }

    /**
     * 校验器把 {@code AssertParam} / {@code Form#validate()} 抛出的异常包成了 {@code ValidationException}
     * （Hibernate 的 HV000028）—— 解包后按原类型渲染，不让「参数错误」变成「校验器内部故障」。
     * <p>
     * 解不出 {@code YouyuException} 说明是校验器自身的 bug（NPE 等），按 500 处理：
     * 上一版把它归成 400 + error 日志，等于把服务端故障伪装成用户错误，正是这次要消除的模式。
     */
    @ExceptionHandler(ValidationException.class)
    public Result<Object> handleValidationInternal(ValidationException ex, HttpServletRequest request,
                                                   HttpServletResponse response) {
        YouyuException youyu = findYouyu(ex);
        if (youyu != null) {
            return render(youyu, request, response);
        }
        log.error("校验器内部异常：", ex.getCause() == null ? ex : ex.getCause());
        setStatus(response, GenericErrorCode.INTERNAL_ERROR.httpStatus());
        return error(GenericErrorCode.INTERNAL_ERROR, I18N.resolve(GenericErrorCode.INTERNAL_ERROR.msgKey()));
    }

    // ==================== Sentinel ====================

    /**
     * 限流 / 熔断 / 系统保护。
     * <p>
     * 只留一个 handler，用类型分支决定文案与状态：{@code AuthorityException} 是 403，其余都是 429。
     * 拆成 6 个 {@code @ExceptionHandler} 时，新增一种 BlockException 就会漏接，落到兜底 500。
     */
    @ExceptionHandler(BlockException.class)
    public Result<Object> handleBlockException(BlockException ex, HttpServletResponse response) {
        boolean denied = ex instanceof AuthorityException;
        ErrorCode code = denied ? GenericErrorCode.FORBIDDEN : GenericErrorCode.TOO_MANY_REQUESTS;
        setStatus(response, code.httpStatus());
        log.warn("Sentinel 拦截: type={}", ex.getClass().getSimpleName());
        return error(code, I18N.resolve(blockExceptionKey(ex)));
    }

    private static String blockExceptionKey(BlockException ex) {
        if (ex instanceof FlowException) {
            return BaseI18nKey.SENTINEL_FLOW_CONTROL;
        }
        if (ex instanceof DegradeException) {
            return BaseI18nKey.SENTINEL_DEGRADE;
        }
        if (ex instanceof ParamFlowException) {
            return BaseI18nKey.SENTINEL_PARAM_FLOW;
        }
        if (ex instanceof SystemBlockException) {
            return BaseI18nKey.SENTINEL_SYSTEM_BLOCK;
        }
        if (ex instanceof AuthorityException) {
            return BaseI18nKey.SENTINEL_AUTHORITY_DENIED;
        }
        return BaseI18nKey.COMMON_SERVER_ERROR;
    }

    // ==================== 请求绑定类：真实 400 ====================

    /**
     * {@code @Valid} / 表单绑定失败。
     * <p>
     * 文案<b>原样透传</b>：{@code FormValidator} 已经用规则注解配好的模板生成好了文案，这里再
     * 「猜它是不是 key」只会把正常文案替换成通用提示（上一版的 {@code resolveValidateMessage} +
     * {@code KEY_LIKE} 正则干的就是这件事）。
     */
    @ExceptionHandler({MethodArgumentNotValidException.class, BindException.class})
    public Result<Object> handleValidationException(BindException ex, HttpServletResponse response) {
        setStatus(response, GenericErrorCode.PARAM_INVALID.httpStatus());
        String message = joinMessages(ex.getAllErrors().stream().map(ObjectError::getDefaultMessage).toList());
        log.info("参数校验失败: count={}", ex.getErrorCount());
        return error(GenericErrorCode.PARAM_INVALID, message);
    }

    /**
     * 方法级校验失败（{@code @Validated} 标在 Controller 上，约束直接写在参数上）。
     * <p>
     * {@link ConstraintViolationException} 是 {@link ValidationException} 的子类但 {@code getCause()} 为空，
     * 不单独接会被判成「校验器内部异常」——明明是调用方传参错误，却打 error 日志 + 堆栈，还丢了字段名。
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public Result<Object> handleConstraintViolation(ConstraintViolationException ex, HttpServletResponse response) {
        setStatus(response, GenericErrorCode.PARAM_INVALID.httpStatus());
        log.info("参数校验失败: count={}", ex.getConstraintViolations().size());
        List<String> messages = ex.getConstraintViolations().stream()
                .map(ConstraintViolation::getMessage)
                .toList();
        return error(GenericErrorCode.PARAM_INVALID, joinMessages(messages));
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public Result<Object> handleMissingParameter(MissingServletRequestParameterException ex, HttpServletResponse response) {
        log.info("缺少必需参数: name={}, type={}", ex.getParameterName(), ex.getParameterType());
        setStatus(response, GenericErrorCode.PARAM_INVALID.httpStatus());
        return error(GenericErrorCode.PARAM_INVALID, I18N.resolve(GenericErrorCode.PARAM_INVALID.msgKey()));
    }

    /** 参数类型不匹配（{@code ?productId=abc} 传给 {@code Long}）：只返回固定文案，原始 message 含目标类型等内部信息 */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public Result<Object> handleTypeMismatch(MethodArgumentTypeMismatchException ex, HttpServletResponse response) {
        log.info("参数类型不匹配: name={}, type={}", ex.getName(), ex.getRequiredType());
        setStatus(response, GenericErrorCode.PARAM_INVALID.httpStatus());
        return error(GenericErrorCode.PARAM_INVALID, I18N.resolve(GenericErrorCode.PARAM_INVALID.msgKey()));
    }

    /** 请求体无法解析（JSON 语法错误、字段类型对不上） */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public Result<Object> handleMessageNotReadable(HttpMessageNotReadableException ex, HttpServletResponse response) {
        log.info("请求体解析失败: type={}", ex.getMostSpecificCause().getClass().getSimpleName());
        setStatus(response, GenericErrorCode.PARAM_INVALID.httpStatus());
        return error(GenericErrorCode.PARAM_INVALID, I18N.resolve(GenericErrorCode.PARAM_INVALID.msgKey()));
    }

    // ==================== 其他 4xx ====================

    /** 上传文件超过大小上限：413，落进兜底会变成「客户端传了大文件却报服务端故障」 */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public Result<Object> handleMaxUploadSizeExceeded(MaxUploadSizeExceededException ex, HttpServletResponse response) {
        log.warn("上传文件超过大小限制: {}", ex.getMessage());
        setStatus(response, GenericErrorCode.PAYLOAD_TOO_LARGE.httpStatus());
        return error(GenericErrorCode.PAYLOAD_TOO_LARGE, I18N.resolve(GenericErrorCode.PAYLOAD_TOO_LARGE.msgKey()));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public Result<Object> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex, HttpServletResponse response) {
        log.warn("请求方法不支持: method={}, supported={}", ex.getMethod(), ex.getSupportedHttpMethods());
        setStatus(response, GenericErrorCode.METHOD_NOT_ALLOWED.httpStatus());
        return error(GenericErrorCode.METHOD_NOT_ALLOWED, I18N.resolve(GenericErrorCode.METHOD_NOT_ALLOWED.msgKey()));
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public Result<Object> handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException ex, HttpServletResponse response) {
        log.warn("请求内容类型不支持: contentType={}, supported={}", ex.getContentType(), ex.getSupportedMediaTypes());
        setStatus(response, GenericErrorCode.UNSUPPORTED_MEDIA_TYPE.httpStatus());
        return error(GenericErrorCode.UNSUPPORTED_MEDIA_TYPE, I18N.resolve(GenericErrorCode.UNSUPPORTED_MEDIA_TYPE.msgKey()));
    }

    /**
     * 路由不存在。
     * <p>
     * 状态是协议事实（Spring 已经判定 404），码取自码表；这里不复用触发它的异常类型，
     * 因为 {@link NoHandlerFoundException} 在某些配置下根本不会抛（默认落到静态资源处理）。
     */
    @ExceptionHandler({NoResourceFoundException.class, NoHandlerFoundException.class})
    public Result<Object> handleNotFound(Exception ex, HttpServletResponse response) {
        log.warn("请求路径不存在: {}", ex.getMessage());
        // 状态取码表声明（NOT_FOUND 是协议级 404，不再用 BUSINESS + 手写 setStatus 拼出来）
        setStatus(response, GenericErrorCode.NOT_FOUND.httpStatus());
        return error(GenericErrorCode.NOT_FOUND, I18N.resolve(GenericErrorCode.NOT_FOUND.msgKey()));
    }

    /**
     * Spring 自带状态语义的异常（含 Framework 6.1+ 的 {@code HandlerMethodValidationException}、
     * {@code HttpMediaTypeNotAcceptableException} 等）按自身状态返回。
     * <p>
     * 不接会被 {@link #handleGenericException} 吞成 500 —— 兜底的 {@code @ExceptionHandler(Exception.class)}
     * 优先级高于 {@code ResponseStatusExceptionResolver}，这是 Spring MVC 里最容易踩的一脚。
     * <p>
     * 文案按状态取：码表里有的状态用它自己的 key（405 → 方法不支持、415 → 媒体类型不支持），
     * 不再一律回「参数不合法」——那正是「状态和文案打架」的来源。
     */
    @ExceptionHandler(ResponseStatusException.class)
    public Result<Object> handleResponseStatus(ResponseStatusException ex, HttpServletResponse response) {
        int status = ex.getStatusCode().value();
        boolean clientError = status < HttpStatus.INTERNAL_SERVER_ERROR.value();
        if (clientError) {
            log.warn("请求状态异常: status={}, reason={}", status, ex.getReason());
        } else {
            log.error("请求状态异常（5xx）: status={}, reason={}", status, ex.getReason(), ex);
        }
        setStatus(response, status);
        ErrorCode code = GenericErrorCode.ofHttpStatus(status);
        String msgKey = code != null ? code.msgKey()
                : (clientError ? BaseI18nKey.COMMON_INVALID_PARAM : BaseI18nKey.COMMON_SERVER_ERROR);
        return Result.error(code != null ? code.code() : String.valueOf(status), I18N.resolve(msgKey));
    }

    // ==================== 兜底 ====================

    @ExceptionHandler(Exception.class)
    public Result<Object> handleGenericException(Exception ex, HttpServletResponse response) {
        log.error("未预期异常：", ex);
        setStatus(response, GenericErrorCode.INTERNAL_ERROR.httpStatus());
        // 固定文案，不透传 ex.getMessage()：技术异常的 message 常含 SQL / 类名 / 路径等内部细节
        return error(GenericErrorCode.INTERNAL_ERROR, I18N.resolve(GenericErrorCode.INTERNAL_ERROR.msgKey()));
    }

    // ==================== 内部实现 ====================

    /** 组响应体：码取自码表，文案已解析 */
    private static Result<Object> error(ErrorCode code, String message) {
        return Result.error(code.code(), message);
    }

    /**
     * 渲染一次失败：写状态码 → 记指标 → 解析文案 → 组响应体。全仓库只有这一处。
     */
    private Result<Object> render(YouyuException ex, HttpServletRequest request, HttpServletResponse response) {
        int status = ex.httpStatus();
        String route = routeOf(request);
        setStatus(response, status);
        logRejection(ex, status, route);

        String message = I18N.resolve(ex.msgKey(), ex.args());
        Result<Object> body = Result.error(ex.code(), message);
        if (ex.spec().ext() != null) {
            body.setExt(ex.spec().ext());
        }
        // 只统计「HTTP 状态码表达不了」的那部分；4xx / 429 / 5xx 已由 http_server_requests 覆盖
        if (status == HttpStatus.OK.value()) {
            apiErrorMetrics.recordMasked(ex.fault(), ex.code(), route, ex.msgKey());
        }
        return body;
    }

    /**
     * 日志级别按「谁需要看到」分，且<b>拒绝日志一律 info 起步</b>：
     * <ul>
     *   <li>5xx → error + 堆栈（服务端故障，必须有人查）；</li>
     *   <li>认证 / 权限 / 限流 → warn（安全事件，值得留痕）；</li>
     *   <li>业务拒绝 / 参数不合法 → <b>info</b>，单行、不带堆栈（这类失败量正常，但生产文件日志
     *       默认只收 INFO 及以上，降到 debug 等于「线上永远看不到」，排查时只剩 4xx 计数）。</li>
     * </ul>
     * 刻意<b>不</b>打异常堆栈：这些是业务拒绝，堆栈只说明「在哪个方法抛的」，而这条日志已经带了
     * route + code + key，信息更直接，也不会把日志撑大几个数量级。
     * <p>
     * 日志里打的是 <b>msgKey</b> 而不是译文：稳定、可聚合、不受线程 Locale 影响。
     * 需要按量看趋势时用 {@code youyu_api_errors_total{fault,uri}}（业务拒绝）与
     * {@code http_server_requests{status}}（4xx/429），日志只负责「哪一次、哪个 key」。
     */
    private static void logRejection(YouyuException ex, int status, String route) {
        if (status >= HttpStatus.INTERNAL_SERVER_ERROR.value()) {
            log.error("业务异常升级为服务端故障: route={}, fault={}, code={}, key={}",
                    route, ex.fault(), ex.code(), ex.msgKey(), ex);
            return;
        }
        switch (ex.fault()) {
            case UNAUTHORIZED, FORBIDDEN -> log.warn("认证/权限失败: route={}, code={}, key={}",
                    route, ex.code(), ex.msgKey());
            case RATE_LIMIT -> log.warn("请求被限流: route={}, code={}, key={}",
                    route, ex.code(), ex.msgKey());
            case BUSINESS -> log.info("业务拒绝: route={}, code={}, key={}",
                    route, ex.code(), ex.msgKey());
            case CLIENT -> log.info("调用方违约: route={}, code={}, key={}",
                    route, ex.code(), ex.msgKey());
            // 5xx 已在上面 return；能走到这里说明码表把 SERVER 的码声明成了非 5xx 状态
            case SERVER -> log.error("服务端故障（码表声明了非 5xx 状态）: route={}, code={}, key={}",
                    route, ex.code(), ex.msgKey());
        }
    }

    /** 控制器模板（{@code /order/{id}}），不是真实路径 —— 基数可控，能和 http_server_requests 的 uri 对齐 */
    private static String routeOf(HttpServletRequest request) {
        if (request == null) {
            return ApiErrorMetrics.UNMAPPED_URI;
        }
        Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        return pattern == null ? ApiErrorMetrics.UNMAPPED_URI : pattern.toString();
    }

    /** 沿 cause 链找业务异常；Hibernate / Spring 会包 1~3 层，深度有界且防自引用 */
    private static @Nullable YouyuException findYouyu(Throwable ex) {
        Throwable current = ex;
        for (int depth = 0; depth < MAX_CAUSE_DEPTH && current != null; depth++) {
            if (current instanceof YouyuException youyu) {
                return youyu;
            }
            if (current.getCause() == current) {
                return null;
            }
            current = current.getCause();
        }
        return null;
    }

    /** 多条校验错误用 CRLF 拼接；全空时退回通用文案，避免响应里出现 "null" */
    private static String joinMessages(List<String> messages) {
        StringBuilder sb = new StringBuilder();
        for (String text : messages) {
            if (text == null || text.isBlank()) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append("\r\n");
            }
            sb.append(text);
        }
        return sb.isEmpty() ? I18N.resolve(BaseI18nKey.COMMON_INVALID_PARAM) : sb.toString();
    }

    /**
     * 写状态码，响应已提交时跳过并留日志。
     * <p>
     * 导出 / 流式接口在响应头已经发出去之后才抛异常，此时 {@code setStatus} 会抛
     * {@link IllegalStateException}，把原始异常盖掉，日志里只剩这条二次异常。
     */
    private static void setStatus(HttpServletResponse response, int status) {
        if (!response.isCommitted()) {
            response.setStatus(status);
            return;
        }
        log.warn("响应已提交，无法写入状态码 {}，异常响应可能已被截断", status);
    }
}

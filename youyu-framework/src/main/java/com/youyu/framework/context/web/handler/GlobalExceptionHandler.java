package com.youyu.framework.context.web.handler;

import java.util.List;
import java.util.regex.Pattern;

import com.alibaba.csp.sentinel.slots.block.BlockException;
import com.alibaba.csp.sentinel.slots.block.authority.AuthorityException;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeException;
import com.alibaba.csp.sentinel.slots.block.flow.FlowException;
import com.alibaba.csp.sentinel.slots.block.flow.param.ParamFlowException;
import com.alibaba.csp.sentinel.slots.system.SystemBlockException;
import com.youyu.common.i18n.I18N;
import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.model.Result;
import com.youyu.common.exception.AuthFailException;
import com.youyu.common.exception.DomainException;
import com.youyu.common.exception.ErrorMessageException;
import com.youyu.common.exception.PermissionException;
import com.youyu.common.validator.ValidateException;
import com.youyu.framework.metrics.ApiErrorMetrics;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.ValidationException;
import lombok.extern.slf4j.Slf4j;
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
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 全局异常处理器
 * <p>
 * traceId 懒加载说明：不再手动 setTraceId，Result.getRootTraceId() 会自动从 SLF4J MDC 取值
 * （MDC 由 GlobalLogFilter 在请求入口处写入 rootTraceId-spanId）。
 * 序列化时 Jackson/FastJSON 会读取 getter，自动带出 rootTraceId 到响应 JSON 中。
 */
@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    /** i18n key 形态：至少一段点分隔、无空白（user.username.required）。纯文本文案不会命中 */
    private static final Pattern KEY_LIKE = Pattern.compile("[A-Za-z0-9_\\-]+(\\.[A-Za-z0-9_\\-]+)+");

    @Resource
    private ApiErrorMetrics apiErrorMetrics;

    /**
     * 兜底的 BlockException（FlowException 等有更具体的处理器）。
     * <p>
     * {@code AuthorityException} 有独立的 {@code @ExceptionHandler}，Spring 会优先命中更具体的那个，
     * 这里不再重复判断 instanceof。
     */
    @ExceptionHandler(BlockException.class)
    public Result<Object> handleBlockException(BlockException ex, HttpServletResponse response) {
        String message = I18N.msg(getBlockExceptionKey(ex));
        setStatus(response, HttpStatus.TOO_MANY_REQUESTS.value());
        return Result.error(Result.TOO_MANY_REQUESTS, message);
    }

    @ExceptionHandler(FlowException.class)
    public Result<Object> handleFlowException(FlowException ex, HttpServletResponse response) {
        setStatus(response, HttpStatus.TOO_MANY_REQUESTS.value());
        String message = I18N.msg(BaseI18nKey.SENTINEL_FLOW_CONTROL);
        return Result.error(Result.TOO_MANY_REQUESTS, message);
    }

    @ExceptionHandler(DegradeException.class)
    public Result<Object> handleDegradeException(DegradeException ex, HttpServletResponse response) {
        setStatus(response, HttpStatus.TOO_MANY_REQUESTS.value());
        String message = I18N.msg(BaseI18nKey.SENTINEL_DEGRADE);
        return Result.error(Result.TOO_MANY_REQUESTS, message);
    }

    @ExceptionHandler(ParamFlowException.class)
    public Result<Object> handleParamFlowException(ParamFlowException ex, HttpServletResponse response) {
        setStatus(response, HttpStatus.TOO_MANY_REQUESTS.value());
        String message = I18N.msg(BaseI18nKey.SENTINEL_PARAM_FLOW);
        return Result.error(Result.TOO_MANY_REQUESTS, message);
    }

    @ExceptionHandler(SystemBlockException.class)
    public Result<Object> handleSystemBlockException(SystemBlockException ex, HttpServletResponse response) {
        setStatus(response, HttpStatus.TOO_MANY_REQUESTS.value());
        String message = I18N.msg(BaseI18nKey.SENTINEL_SYSTEM_BLOCK);
        return Result.error(Result.TOO_MANY_REQUESTS, message);
    }

    @ExceptionHandler(AuthorityException.class)
    public Result<Object> handleAuthorityException(AuthorityException ex, HttpServletResponse response) {
        setStatus(response, HttpStatus.FORBIDDEN.value());
        String message = I18N.msg(BaseI18nKey.SENTINEL_AUTHORITY_DENIED);
        // 与其他 403 路径统一用 403002（权限不足），不再返回裸 "403"，避免同一个语义两种码
        return Result.error(Result.PERMISSION_DENIED, message);
    }

    /**
     * 领域异常。
     * <p>
     * body code 保持业务码（前端主要看它），HTTP 状态走 {@link #protocolStatusOf} 白名单：
     * 默认 400 仍是 <b>200</b>（业务规则不满足，不算 HTTP 错误，不进 4xx 面板、不进告警），
     * 只有显式业务码 429 / 401001 / 403001 / 403002 才映射成真实状态；业务侧不再产生 500。
     */
    @ExceptionHandler(DomainException.class)
    public Result<Object> handleDomainException(DomainException ex, HttpServletResponse response) {
        log.warn("领域异常: {}", ex.getMessage());
        String code = ex.getCode();
        int status = protocolStatusOf(code);
        setStatus(response, status);
        // 只统计「HTTP 200 掩盖的失败」：状态码已经能表达（429/401/403）的，
        // 交给 http_server_requests 记，避免同一个错误两条曲线。
        if (status == HttpStatus.OK.value()) {
            apiErrorMetrics.record(ApiErrorMetrics.DOMAIN);
            // 默认的 400 / 通用业务码 400001 是兜底码，记进业务码维度会让 TopN 被垃圾值占满
            if (!code.isBlank() && !Result.BAD_REQUEST.equals(code)
                    && !Result.ERROR.equals(code) && !Result.BUSINESS_ERROR.equals(code)) {
                apiErrorMetrics.recordBusiness(code);
            }
        }
        return Result.error(code, ex.getMessage());
    }

    /**
     * 请求方法不支持（例如用 GET 访问只接受 POST 的端点）。
     * <p>
     * 不处理时会被下面的 {@code Exception} 兜底成 500，把「客户端用错方法」误报为服务端故障，
     * 既误导排查也会污染错误率监控。
     */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public Result<Object> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex, HttpServletResponse response) {
        log.warn("请求方法不支持: method={}, supported={}", ex.getMethod(), ex.getSupportedHttpMethods());
        setStatus(response, HttpStatus.METHOD_NOT_ALLOWED.value());
        return Result.error(String.valueOf(HttpStatus.METHOD_NOT_ALLOWED.value()),
                I18N.msg(BaseI18nKey.COMMON_METHOD_NOT_ALLOWED));
    }

    /**
     * 请求内容类型不支持（例如 multipart/json 端点收到其他 Content-Type）。
     */
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public Result<Object> handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException ex, HttpServletResponse response) {
        log.warn("请求内容类型不支持: contentType={}, supported={}", ex.getContentType(), ex.getSupportedMediaTypes());
        setStatus(response, HttpStatus.UNSUPPORTED_MEDIA_TYPE.value());
        return Result.error(String.valueOf(HttpStatus.UNSUPPORTED_MEDIA_TYPE.value()),
                I18N.msg(BaseI18nKey.COMMON_MEDIA_TYPE_NOT_SUPPORTED));
    }

    /**
     * 路径不存在。
     * <p>
     * {@link NoResourceFoundException}：Spring 6.1+ 静态资源未命中时抛出；
     * {@link NoHandlerFoundException}：开启 {@code throwExceptionIfNoHandlerFound} 后由映射层抛出。
     * 两者都应返回 404 而不是 500。
     */
    @ExceptionHandler({NoResourceFoundException.class, NoHandlerFoundException.class})
    public Result<Object> handleNotFound(Exception ex, HttpServletResponse response) {
        log.warn("请求路径不存在: {}", ex.getMessage());
        setStatus(response, HttpStatus.NOT_FOUND.value());
        return Result.error(String.valueOf(HttpStatus.NOT_FOUND.value()),
                I18N.msg(BaseI18nKey.COMMON_NOT_FOUND));
    }

    /**
     * 请求参数校验失败（{@code @Valid} / {@code @Validated} 表单绑定）。
     * <p>
     * 返回 400 而不是 500：这是客户端传参问题，不是服务端故障，混在 500 里既误导排查，
     * 也会把正常的校验拒绝算进错误率。
     * <p>
     * {@link MethodArgumentNotValidException} 是 {@link BindException} 的子类（@RequestBody 场景），
     * 两者合并处理，提示文本沿用字段注解的 message（i18n key 找不到时原样返回），多条用 CRLF 拼接。
     */
    @ExceptionHandler({MethodArgumentNotValidException.class, BindException.class})
    public Result<Object> handleValidationException(BindException ex, HttpServletResponse response) {
        setStatus(response, HttpStatus.BAD_REQUEST.value());
        List<ObjectError> allErrors = ex.getAllErrors();
        StringBuilder sb = new StringBuilder();
        for (ObjectError allError : allErrors) {
            String text = allError.getDefaultMessage();
            // message 可能为空（分组校验未配置 message 时），跳过而不是拼出 "null"
            if (text == null || text.isBlank()) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append("\r\n");
            }
            sb.append(resolveValidateMessage(text));
        }
        if (sb.isEmpty()) {
            return Result.error(Result.BAD_REQUEST,
                    I18N.msg(BaseI18nKey.COMMON_INVALID_PARAM));
        }
        String message = sb.toString();
        log.warn("参数校验失败: {}", message);
        return Result.error(Result.BAD_REQUEST, message);
    }

    /**
     * 解析单条校验提示。
     * <p>
     * 进来的可能是已格式化的文案（"用户名不能为空"），也可能是 i18n key
     * （DTO 注解上的 {@code message = "user.username.required"}，或 {@code ValidateError} 的 "@validate.required"）。
     * <p>
     * key 解析不到时不能原样返回：调用方看到 {@code @validate.required} / {@code user.username.required}
     * 既看不懂，也把内部约定漏了出去。这里降级成通用文案并留一条 warn，方便补文案。
     */
    private String resolveValidateMessage(String text) {
        String key = text.startsWith("@") ? text.substring(1) : text;
        String resolved = I18N.msg(key);
        if (resolved.equals(key) && KEY_LIKE.matcher(key).matches()) {
            log.warn("参数校验文案缺少 i18n 配置: {}", key);
            apiErrorMetrics.recordMissingI18nKey(key);
            return I18N.msg(BaseI18nKey.COMMON_INVALID_PARAM);
        }
        return resolved;
    }

    /**
     * 校验器内部异常（Hibernate 包装的 HV000028、{@code Form} 的 validate 里抛出的 RuntimeException）。
     * <p>
     * {@code Form} 的 preHandle / validate / postHandle 里抛出的 RuntimeException 会被 Hibernate 包成
     * {@link ValidationException}；不接就会落进兜底 500，把「参数/规则问题」误报成服务端故障。
     * 这里统一按 400 返回：只有 cause 是调用方语义明确的几类才透传文案，
     * 其他（NPE 等真 bug）用通用文案 + error 日志，避免把内部细节写进响应。
     * <p>
     * {@link ConstraintViolationException} 虽然也是它的子类，但走
     * {@link #handleConstraintViolation}，不要在这里判断。
     */
    @ExceptionHandler(ValidationException.class)
    public Result<Object> handleValidationInternalException(ValidationException ex, HttpServletResponse response) {
        Throwable cause = ex.getCause() == null ? ex : ex.getCause();
        boolean clientFacing = cause instanceof ValidateException
                || cause instanceof IllegalArgumentException;
        if (clientFacing) {
            log.warn("校验异常[{}]: {}", cause.getClass().getSimpleName(), cause.getMessage());
        } else {
            log.error("校验器内部异常：", cause);
        }
        setStatus(response, HttpStatus.BAD_REQUEST.value());
        String message = clientFacing && cause.getMessage() != null && !cause.getMessage().isBlank()
                ? cause.getMessage()
                : I18N.msg(BaseI18nKey.COMMON_INVALID_PARAM);
        return Result.error(Result.BAD_REQUEST, message);
    }

    /**
     * 方法级校验失败（{@code @Validated} 标在 Controller 上，约束直接写在参数上：{@code @Min} / {@code @NotBlank}）。
     * <p>
     * 必须单独接：{@link ConstraintViolationException} 是 {@link ValidationException} 的子类，但它的
     * {@code getCause()} 为空，落进 {@link #handleValidationInternalException} 会被判成「校验器内部异常」——
     * 明明是调用方传参错误，却打 error 日志 + 堆栈，还丢了字段名。
     * <p>
     * 返回真实 400：与 {@code @Valid} 失败同类，属调用方契约错误，不记 {@code youyu_api_errors}。
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public Result<Object> handleConstraintViolation(ConstraintViolationException ex, HttpServletResponse response) {
        StringBuilder sb = new StringBuilder();
        for (ConstraintViolation<?> violation : ex.getConstraintViolations()) {
            String text = violation.getMessage();
            if (text == null || text.isBlank()) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append("\r\n");
            }
            sb.append(resolveValidateMessage(text));
        }
        setStatus(response, HttpStatus.BAD_REQUEST.value());
        // 原始 message 带参数路径（create.username: 不能为空），排障要看；响应里只放文案
        log.warn("参数校验失败: {}", ex.getMessage());
        String message = sb.isEmpty() ? I18N.msg(BaseI18nKey.COMMON_INVALID_PARAM) : sb.toString();
        return Result.error(Result.BAD_REQUEST, message);
    }

    /**
     * 缺少必需的请求参数（例如 {@code /file/url} 没传 fileId、{@code /file/download} 没传 t）。
     * <p>
     * 与参数校验失败归为同一类：属客户端调用错误，返回 400 而不是被兜成 500。
     */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public Result<Object> handleMissingParameter(MissingServletRequestParameterException ex, HttpServletResponse response) {
        log.warn("缺少必需参数: name={}, type={}", ex.getParameterName(), ex.getParameterType());
        setStatus(response, HttpStatus.BAD_REQUEST.value());
        return Result.error(Result.BAD_REQUEST,
                I18N.msg(BaseI18nKey.COMMON_INVALID_PARAM));
    }

    /**
     * 参数类型不匹配（例如 {@code ?productId=abc} 传给 {@code Long}）。
     * <p>
     * 不是 {@link IllegalArgumentException}，不单独处理会被兜底成 500。
     * 只返回固定文案：原始 message 含目标类型等内部信息。
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public Result<Object> handleTypeMismatch(MethodArgumentTypeMismatchException ex, HttpServletResponse response) {
        log.warn("参数类型不匹配: name={}, value={}", ex.getName(), ex.getValue());
        setStatus(response, HttpStatus.BAD_REQUEST.value());
        return Result.error(Result.BAD_REQUEST,
                I18N.msg(BaseI18nKey.COMMON_INVALID_PARAM));
    }

    /**
     * 请求体无法解析（JSON 语法错误、字段类型对不上）。
     * <p>
     * 同属客户端传参问题，返回 400 而不是 500。
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public Result<Object> handleMessageNotReadable(HttpMessageNotReadableException ex, HttpServletResponse response) {
        log.warn("请求体解析失败: {}", ex.getMessage());
        setStatus(response, HttpStatus.BAD_REQUEST.value());
        return Result.error(Result.BAD_REQUEST,
                I18N.msg(BaseI18nKey.COMMON_INVALID_PARAM));
    }

    /**
     * 上传文件超过大小上限（basics 配的 {@code max-file-size=200MB}）。
     * <p>
     * 不接会落进兜底 500：客户端传了个大文件，却报成「服务端故障」，还会把 5xx 率推上去触发告警。
     * 按语义返回 413，body code 用裸状态码，与 404 / 405 / 415 保持同一套写法。
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public Result<Object> handleMaxUploadSizeExceeded(MaxUploadSizeExceededException ex, HttpServletResponse response) {
        log.warn("上传文件超过大小限制: {}", ex.getMessage());
        setStatus(response, HttpStatus.PAYLOAD_TOO_LARGE.value());
        return Result.error(String.valueOf(HttpStatus.PAYLOAD_TOO_LARGE.value()),
                I18N.msg(BaseI18nKey.COMMON_UPLOAD_TOO_LARGE));
    }

    /**
     * 参数类异常归一化处理。
     * <p>
     * 两类来源语义相同 —— 调用方给的参数不合法，统一返回 <b>HTTP 200 + body code 400</b> 并透传 message：
     * <ul>
     *   <li>{@link IllegalArgumentException}：JDK / {@code AssertParam} 断言失败</li>
     *   <li>{@link ValidateException}：{@code Form} 表单自定义校验失败</li>
     * </ul>
     * 保持 200 是刻意的：这是业务代码主动断言的结果，不是 HTTP 层错误（真正提升为 400 的只有
     * 请求绑定失败——{@code @Valid} / 缺参 / 类型不匹配 / 请求体解析失败，见上面几个 handler）。
     * 不处理会落到 {@link #handleGenericException} 兜底成 500，把「参数错了」误报为服务端故障。
     * <p>
     * 透传 message 是刻意的：这两类异常的文案都是写给调用方看的（含国际化后的提示），
     * 外层需要知道具体错在哪；message 为空时退回通用文案。
     */
    @ExceptionHandler({IllegalArgumentException.class, ValidateException.class})
    public Result<Object> handleParameterException(RuntimeException ex) {
        log.warn("参数异常[{}]: {}", ex.getClass().getSimpleName(), ex.getMessage());
        apiErrorMetrics.record(ApiErrorMetrics.VALIDATION);
        String message = (ex.getMessage() == null || ex.getMessage().isBlank())
                ? I18N.msg(BaseI18nKey.COMMON_INVALID_PARAM)
                : ex.getMessage();
        return Result.error(Result.BAD_REQUEST, message);
    }

    /**
     * 认证失败（如刷新接口拿到无效凭据）：调用方问题，按 401 返回，不按未预期异常记 error 日志。
     */
    @ExceptionHandler(AuthFailException.class)
    public Result<Object> handleAuthFailException(AuthFailException ex, HttpServletResponse response) {
        log.warn("认证失败: {}", ex.getMessage());
        setStatus(response, HttpStatus.UNAUTHORIZED.value());
        return Result.error(ex.getCode(), ex.getMessage());
    }

    /**
     * 权限不足：调用方没有权限，按 403 返回。
     */
    @ExceptionHandler(PermissionException.class)
    public Result<Object> handlePermissionException(PermissionException ex, HttpServletResponse response) {
        log.warn("权限不足: {}", ex.getMessage());
        setStatus(response, HttpStatus.FORBIDDEN.value());
        return Result.error(ex.getCode(), ex.getMessage());
    }

    /**
     * 带业务码的通用业务异常（如 {@code RedisRateLimiter} 抛的 429 限流）。
     * <p>
     * 不接会落到兜底处理器：body 变成固定的 500 文案，业务码和 message 全丢，
     * 限流还会被误记成服务端故障。这里按 body 里的码还原状态码与文案。
     * <p>
     * 注意白名单外的业务码（含 {@code code=400}）仍然返回 <b>HTTP 200</b> —— 见 {@link #protocolStatusOf}。
     */
    @ExceptionHandler(ErrorMessageException.class)
    public Result<Object> handleErrorMessageException(ErrorMessageException ex, HttpServletResponse response) {
        Result<?> payload = ex.getResult();
        // 兜底走通用业务码：ErrorMessageException 的构造器都会回填 output，这里只是防御，
        // 不能回落到 500 —— protocolStatusOf 已不再把 500 映射成 HTTP 500，会得到「200 + body 500」的矛盾响应
        String code = (payload == null || payload.getCode() == null) ? Result.BUSINESS_ERROR : payload.getCode();
        String message = (payload == null || payload.getMessage() == null) ? ex.getMessage() : payload.getMessage();
        int status = protocolStatusOf(code);
        setStatus(response, status);
        // 业务异常不产生 HTTP 5xx（protocolStatusOf 白名单不含 500），统一 warn 即可；
        // 真正的未预期故障由 handleGenericException 兜底打 error 日志
        log.warn("业务异常[{}]: {}", code, message);
        Result<Object> body = Result.error(code, message);
        if (payload != null) {
            body.setExt(payload.getExt());
        }
        return body;
    }

    @ExceptionHandler(Exception.class)
    public Result<Object> handleGenericException(Exception ex, HttpServletResponse response) {
        log.error("未预期异常：", ex);
        setStatus(response, HttpStatus.INTERNAL_SERVER_ERROR.value());
        // 固定文案，不透传 ex.getMessage()：技术异常的 message 常含 SQL / 类名 / 路径等内部细节
        return Result.error(String.valueOf(HttpStatus.INTERNAL_SERVER_ERROR.value()),
                I18N.msg(BaseI18nKey.COMMON_SERVER_ERROR));
    }

    /**
     * 业务码 → HTTP 状态（<b>白名单</b>，不是全量映射）。
     * <p>
     * 只认有标准 HTTP 语义、且客户端/基础设施无需业务知识就能处理的码：
     * 429 限流、401001 未认证、403001/403002 权限。
     * <p>
     * 403003（强制改密）刻意<b>不</b>提升：它是员工首次登录的预期状态，提升成 403
     * 会让每个新员工的每次业务请求都污染 4xx 错误率；网关直接返回 200 + 该码。
     * <p>
     * 注意：此处不做 500 映射 —— 真正的未预期故障由 {@link #handleGenericException}
     * 直接 {@code setStatus(500)}；业务异常即使携带 500 也不应提升为 HTTP 500（会被误记为服务端故障）。
     * <p>
     * <b>其余一律 200</b>，包括 400：400 在本项目代表「业务规则不满足」（库存不足、状态不允许、
     * 额度不够……），具体是哪一条只有 body 的 code/message 知道。把它映射成 HTTP 400 会让 4xx
     * 变成一个大杂烩、面板上看不出原因，还会把正常的业务拒绝推高错误率。这类失败要看
     * {@code youyu_api_errors_total} / {@code youyu_api_business_errors_total}，不进 4xx、不进告警。
     */
    private static int protocolStatusOf(String code) {
        return switch (code) {
            case Result.TOO_MANY_REQUESTS -> HttpStatus.TOO_MANY_REQUESTS.value();
            case Result.UNAUTHORIZED -> HttpStatus.UNAUTHORIZED.value();
            case Result.FORBIDDEN, Result.PERMISSION_DENIED -> HttpStatus.FORBIDDEN.value();
            // 400、500 及一切业务码：保持 HTTP 200，见方法注释；真正的 500 由 handleGenericException 直接 setStatus
            default -> HttpStatus.OK.value();
        };
    }

    /**
     * 写状态码，响应已提交时跳过并留日志。
     * <p>
     * 导出 / 流式接口在响应头已经发出去之后才抛异常，此时 {@code setStatus} 会抛
     * {@link IllegalStateException}，把原始异常盖掉，日志里只剩这条二次异常。
     * 状态码改不了，至少不要让处理器自己再炸一次。
     */
    private static void setStatus(HttpServletResponse response, int status) {
        if (!response.isCommitted()) {
            response.setStatus(status);
            return;
        }
        log.warn("响应已提交，无法写入状态码 {}，异常响应可能已被截断", status);
    }

    /**
     * 根据BlockException类型获取对应的国际化key
     */
    private String getBlockExceptionKey(BlockException ex) {
        if (ex instanceof FlowException) {
            return BaseI18nKey.SENTINEL_FLOW_CONTROL;
        } else if (ex instanceof DegradeException) {
            return BaseI18nKey.SENTINEL_DEGRADE;
        } else if (ex instanceof ParamFlowException) {
            return BaseI18nKey.SENTINEL_PARAM_FLOW;
        } else if (ex instanceof SystemBlockException) {
            return BaseI18nKey.SENTINEL_SYSTEM_BLOCK;
        } else if (ex instanceof AuthorityException) {
            return BaseI18nKey.SENTINEL_AUTHORITY_DENIED;
        }
        return BaseI18nKey.COMMON_SERVER_ERROR;
    }
}
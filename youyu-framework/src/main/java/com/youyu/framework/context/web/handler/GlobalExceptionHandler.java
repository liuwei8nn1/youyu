package com.youyu.framework.context.web.handler;

import java.util.List;

import com.alibaba.csp.sentinel.slots.block.BlockException;
import com.alibaba.csp.sentinel.slots.block.authority.AuthorityException;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeException;
import com.alibaba.csp.sentinel.slots.block.flow.FlowException;
import com.alibaba.csp.sentinel.slots.block.flow.param.ParamFlowException;
import com.alibaba.csp.sentinel.slots.system.SystemBlockException;
import com.youyu.common.i18n.I18N;
import com.youyu.common.constant.BaseI18nKey;
import com.youyu.framework.context.*;
import com.youyu.common.model.Result;
import com.youyu.common.exception.AssertException;
import com.youyu.common.exception.AuthFailException;
import com.youyu.common.exception.DomainException;
import com.youyu.common.exception.PermissionException;
import com.youyu.common.validator.ValidateException;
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

    @ExceptionHandler(BlockException.class)
    public Result<Object> handleBlockException(BlockException ex) {
        String message = I18N.msg(getBlockExceptionKey(ex));
        return Result.error(Result.TOO_MANY_REQUESTS, message);
    }

    @ExceptionHandler(FlowException.class)
    public Result<Object> handleFlowException(FlowException ex) {
        String message = I18N.msg(BaseI18nKey.SENTINEL_FLOW_CONTROL);
        return Result.error(Result.TOO_MANY_REQUESTS, message);
    }

    @ExceptionHandler(DegradeException.class)
    public Result<Object> handleDegradeException(DegradeException ex) {
        String message = I18N.msg(BaseI18nKey.SENTINEL_DEGRADE);
        return Result.error(Result.TOO_MANY_REQUESTS, message);
    }

    @ExceptionHandler(ParamFlowException.class)
    public Result<Object> handleParamFlowException(ParamFlowException ex) {
        String message = I18N.msg(BaseI18nKey.SENTINEL_PARAM_FLOW);
        return Result.error(Result.TOO_MANY_REQUESTS, message);
    }

    @ExceptionHandler(SystemBlockException.class)
    public Result<Object> handleSystemBlockException(SystemBlockException ex) {
        String message = I18N.msg(BaseI18nKey.SENTINEL_SYSTEM_BLOCK);
        return Result.error(Result.TOO_MANY_REQUESTS, message);
    }

    @ExceptionHandler(AuthorityException.class)
    public Result<Object> handleAuthorityException(AuthorityException ex) {
        String message = I18N.msg(BaseI18nKey.SENTINEL_AUTHORITY_DENIED);
        return Result.error(String.valueOf(HttpStatus.FORBIDDEN.value()), message);
    }

    @ExceptionHandler(DomainException.class)
    public Result<Object> handleDomainException(DomainException ex) {
        log.warn("领域异常: {}", ex.getMessage());
        return Result.error(ex.getCode(), ex.getMessage());
    }

    /**
     * 请求方法不支持（例如用 GET 访问只接受 POST 的端点）。
     * <p>
     * 不处理时会被下面的 {@code Exception} 兜底成 500，把「客户端用错方法」误报为服务端故障，
     * 既误导排查也会污染错误率监控。
     */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public Result<Object> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex) {
        log.warn("请求方法不支持: method={}, supported={}", ex.getMethod(), ex.getSupportedHttpMethods());
        return Result.error(String.valueOf(HttpStatus.METHOD_NOT_ALLOWED.value()),
                I18N.msg(BaseI18nKey.COMMON_METHOD_NOT_ALLOWED));
    }

    /**
     * 请求内容类型不支持（例如 multipart/json 端点收到其他 Content-Type）。
     */
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public Result<Object> handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException ex) {
        log.warn("请求内容类型不支持: contentType={}, supported={}", ex.getContentType(), ex.getSupportedMediaTypes());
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
    public Result<Object> handleNotFound(Exception ex) {
        log.warn("请求路径不存在: {}", ex.getMessage());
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
    public Result<Object> handleValidationException(BindException ex) {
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
            sb.append(I18N.msg(text));
        }
        if (sb.isEmpty()) {
            return Result.error(String.valueOf(HttpStatus.BAD_REQUEST.value()),
                    I18N.msg(BaseI18nKey.COMMON_INVALID_PARAM));
        }
        String message = sb.toString();
        log.warn("参数校验失败: {}", message);
        return Result.error(String.valueOf(HttpStatus.BAD_REQUEST.value()), message);
    }

    /**
     * 缺少必需的请求参数（例如 {@code /file/url} 没传 fileId、{@code /file/download} 没传 t）。
     * <p>
     * 与参数校验失败归为同一类：属客户端调用错误，返回 400 而不是被兜成 500。
     */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public Result<Object> handleMissingParameter(MissingServletRequestParameterException ex) {
        log.warn("缺少必需参数: name={}, type={}", ex.getParameterName(), ex.getParameterType());
        return Result.error(String.valueOf(HttpStatus.BAD_REQUEST.value()),
                I18N.msg(BaseI18nKey.COMMON_INVALID_PARAM));
    }

    /**
     * 参数类型不匹配（例如 {@code ?productId=abc} 传给 {@code Long}）。
     * <p>
     * 不是 {@link IllegalArgumentException}，不单独处理会被兜底成 500。
     * 只返回固定文案：原始 message 含目标类型等内部信息。
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public Result<Object> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        log.warn("参数类型不匹配: name={}, value={}", ex.getName(), ex.getValue());
        return Result.error(String.valueOf(HttpStatus.BAD_REQUEST.value()),
                I18N.msg(BaseI18nKey.COMMON_INVALID_PARAM));
    }

    /**
     * 请求体无法解析（JSON 语法错误、字段类型对不上）。
     * <p>
     * 同属客户端传参问题，返回 400 而不是 500。
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public Result<Object> handleMessageNotReadable(HttpMessageNotReadableException ex) {
        log.warn("请求体解析失败: {}", ex.getMessage());
        return Result.error(String.valueOf(HttpStatus.BAD_REQUEST.value()),
                I18N.msg(BaseI18nKey.COMMON_INVALID_PARAM));
    }

    /**
     * 参数类异常归一化处理。
     * <p>
     * 三种来源语义相同 —— 调用方给的参数不合法，统一返回 400 并透传 message：
     * <ul>
     *   <li>{@link IllegalArgumentException}：JDK / 业务显式抛出，含 {@code I18N.assert*} 失败</li>
     *   <li>{@link AssertException}：{@code common.util.Assert} 断言失败</li>
     *   <li>{@link ValidateException}：{@code Form} 表单自定义校验失败</li>
     * </ul>
     * 不处理会落到 {@link #handleGenericException} 兜底成 500，把「参数错了」误报为服务端故障。
     * <p>
     * 透传 message 是刻意的：这三类异常的文案都是写给调用方看的（含国际化后的提示），
     * 外层需要知道具体错在哪；message 为空时退回通用文案。
     */
    @ExceptionHandler({IllegalArgumentException.class, AssertException.class, ValidateException.class})
    public Result<Object> handleParameterException(RuntimeException ex) {
        log.warn("参数异常[{}]: {}", ex.getClass().getSimpleName(), ex.getMessage());
        String message = (ex.getMessage() == null || ex.getMessage().isBlank())
                ? I18N.msg(BaseI18nKey.COMMON_INVALID_PARAM)
                : ex.getMessage();
        return Result.error(String.valueOf(HttpStatus.BAD_REQUEST.value()), message);
    }

    @ExceptionHandler(Exception.class)
    public Result<Object> handleGenericException(Exception ex) {
        log.error("未预期异常：", ex);
        if (ex instanceof AuthFailException e) {
            return Result.error(e.getCode(), e.getMessage());
        } else if (ex instanceof PermissionException e) {
            return Result.error(e.getCode(), e.getMessage());
        }
        // 固定文案，不透传 ex.getMessage()：技术异常的 message 常含 SQL / 类名 / 路径等内部细节
        return Result.error(String.valueOf(HttpStatus.INTERNAL_SERVER_ERROR.value()),
                I18N.msg(BaseI18nKey.COMMON_SERVER_ERROR));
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
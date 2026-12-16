package com.youyu.starter.feign;

import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.exception.GenericErrorCode;
import com.youyu.common.i18n.I18N;
import com.youyu.common.model.Result;
import feign.FeignException;
import feign.Request;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.nio.charset.StandardCharsets;

/**
 * 未捕获的 {@link FeignException} 全局兜底：返回 500 + 固定文案，记录 Feign 调用信息和堆栈。
 * 优先于 framework 的 {@code GlobalExceptionHandler} 兜底。
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
@Slf4j
public class FeignExceptionHandler {

    private static final int MAX_LOG_BODY_LENGTH = 8192;
    private static final int MAX_CAUSE_MESSAGE_LENGTH = 512;
    private static final int MAX_CAUSE_DEPTH = 8;

    @ExceptionHandler(FeignException.class)
    public Result<Object> handleFeignException(FeignException ex, HttpServletResponse response) {
        GenericErrorCode code = GenericErrorCode.INTERNAL_ERROR;
        if (!response.isCommitted()) {
            response.setStatus(code.httpStatus());
        }
        Request request = ex.request();
        String method = request != null && request.httpMethod() != null
                ? request.httpMethod().name() : "-";
        String methodKey = request != null && request.requestTemplate() != null
                && request.requestTemplate().methodMetadata() != null
                ? request.requestTemplate().methodMetadata().configKey() : "-";
        String url = request != null ? stripQuery(request.url()) : "-";
        Throwable rootCause = rootCauseOf(ex);
        log.error("Feign 调用失败: type={}, method={}, methodKey={}, url={}, status={}, causeType={}, causeMessage={}, body={}",
                ex.getClass().getSimpleName(), method, methodKey, url, ex.status(),
                rootCause == ex ? "-" : rootCause.getClass().getSimpleName(),
                rootCause == ex ? "-" : causeMessageOf(rootCause), bodyOf(ex.content()), stackTraceOf(ex, rootCause));
        return Result.error(code.code(), I18N.resolve(BaseI18nKey.COMMON_SERVER_ERROR));
    }

    private static String stripQuery(@Nullable String url) {
        if (url == null || url.isBlank()) {
            return "-";
        }
        int index = url.indexOf('?');
        return index >= 0 ? url.substring(0, index) : url;
    }

    private static String bodyOf(@Nullable byte[] body) {
        if (body == null || body.length == 0) {
            return "-";
        }
        String text = new String(body, StandardCharsets.UTF_8).replace('\r', ' ').replace('\n', ' ');
        return text.length() <= MAX_LOG_BODY_LENGTH
                ? text
                : text.substring(0, MAX_LOG_BODY_LENGTH) + "...(truncated)";
    }

    /** 保留 FeignException 的调用栈，但不把异常 message 中可能重复的大响应体再写一遍。 */
    private static Throwable stackTraceOf(FeignException exception, Throwable rootCause) {
        Throwable stackTrace = new Throwable("FeignException stack trace");
        stackTrace.setStackTrace(exception.getStackTrace());
        if (rootCause != exception) {
            Throwable causeSummary = new Throwable(rootCause.getClass().getName() + ": " + causeMessageOf(rootCause));
            causeSummary.setStackTrace(rootCause.getStackTrace());
            stackTrace.initCause(causeSummary);
        }
        return stackTrace;
    }

    private static Throwable rootCauseOf(Throwable exception) {
        Throwable root = exception;
        for (int depth = 0; depth < MAX_CAUSE_DEPTH && root.getCause() != null && root.getCause() != root; depth++) {
            root = root.getCause();
        }
        return root;
    }

    private static String causeMessageOf(Throwable cause) {
        String message = cause.getMessage();
        if (message == null || message.isBlank()) {
            return "-";
        }
        String singleLine = message.replace('\r', ' ').replace('\n', ' ');
        return singleLine.length() <= MAX_CAUSE_MESSAGE_LENGTH
                ? singleLine
                : singleLine.substring(0, MAX_CAUSE_MESSAGE_LENGTH) + "...(truncated)";
    }
}

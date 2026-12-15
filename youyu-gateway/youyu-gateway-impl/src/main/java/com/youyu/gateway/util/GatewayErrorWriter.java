package com.youyu.gateway.util;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.exception.ErrorCode;
import com.youyu.common.exception.GenericErrorCode;
import com.youyu.common.i18n.I18N;
import com.youyu.common.model.Result;
import com.youyu.common.util.JsonUtil;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * 网关写失败响应的唯一出口。
 * <p>
 * 之前 JwtFilter / PermissionFilter / ApiSignatureFilter / InternalPathBlockFilter / WebUtil /
 * GatewayGlobalExceptionHandler 各自写一份「setStatusCode + setContentType + I18N + 序列化」，
 * 状态和码在六处各写了一遍 —— 改一次协议口径要翻六个文件，也容易出现「状态 403、码 403002」这种各写各的偏差。
 * <p>
 * 现在只认 {@link ErrorCode}：<b>状态由 {@code code.httpStatus()} 给出</b>，码与默认文案都取自码表。
 * 需要同码不同文案时用 {@link #write(ServerWebExchange, ErrorCode, String, Object)} 传具体 key；
 * 只有协议状态、没有业务码可对应（网关兜底异常处理器拿到 Spring 的 {@code ResponseStatusException}）时
 * 用 {@link #write(ServerWebExchange, int)}。
 * <p>
 * 全仓库（网关侧）只有这一处把 {@code Result} 序列化进响应体；Filter 和异常处理器里不要再手写一遍。
 */
public final class GatewayErrorWriter {

    private GatewayErrorWriter() {
    }

    /** 用码表自带的文案 */
    public static Mono<Void> write(ServerWebExchange exchange, ErrorCode code) {
        return write(exchange, code, code.msgKey(), null);
    }

    /** 码来自码表，文案用具体 key */
    public static Mono<Void> write(ServerWebExchange exchange, ErrorCode code, String msgKey) {
        return write(exchange, code, msgKey, null);
    }

    /**
     * @param ext 附加数据（如 429 的 {@code retryAfterSeconds}），可空；会进响应体 {@code ext}
     */
    public static Mono<Void> write(ServerWebExchange exchange, ErrorCode code, String msgKey, Object ext) {
        return writeRaw(exchange, code.httpStatus(), code.code(), msgKey, ext);
    }

    /**
     * 按 HTTP 状态写失败响应（网关兜底异常处理器用）。
     * <p>
     * 状态在码表里有协议级码就用它（401 → 401001、404 → "404"、503 → "503" …），码、文案都按码表来；
     * 码表没建模的状态（如 422 / 502）才把状态值原样当 code —— 这是唯一允许的镜像兜底：
     * 不发明业务含义，也不代表业务代码可以自己给码。
     */
    public static Mono<Void> write(ServerWebExchange exchange, int status) {
        ErrorCode code = GenericErrorCode.ofHttpStatus(status);
        if (code != null) {
            return write(exchange, code);
        }
        String msgKey = status < HttpStatus.INTERNAL_SERVER_ERROR.value()
                ? BaseI18nKey.COMMON_INVALID_PARAM
                : BaseI18nKey.COMMON_SERVER_ERROR;
        return writeRaw(exchange, status, String.valueOf(status), msgKey, null);
    }

    private static Mono<Void> writeRaw(ServerWebExchange exchange, int status, String code, String msgKey, Object ext) {
        ServerHttpResponse response = exchange.getResponse();
        if (response.isCommitted()) {
            return response.setComplete();
        }
        response.setStatusCode(HttpStatusCode.valueOf(status));
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);

        // WebFlux 不填充 LocaleContextHolder，显式传 Accept-Language 解析出的 Locale
        Locale locale = exchange.getLocaleContext().getLocale();
        Result<Object> body = Result.error(code, I18N.resolve(msgKey, locale));
        if (ext != null) {
            body.setExt(ext);
        }
        byte[] bytes = JsonUtil.toJson(body).getBytes(StandardCharsets.UTF_8);
        DataBuffer buffer = response.bufferFactory().wrap(bytes);
        return response.writeWith(Mono.just(buffer));
    }
}
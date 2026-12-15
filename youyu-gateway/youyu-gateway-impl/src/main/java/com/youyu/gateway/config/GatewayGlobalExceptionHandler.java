package com.youyu.gateway.config;

import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.model.Result;
import com.youyu.common.util.JsonUtil;
import com.youyu.common.i18n.I18N;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.webflux.error.ErrorWebExceptionHandler;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.buffer.DataBufferFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.ConnectException;
import java.nio.channels.UnresolvedAddressException;
import java.util.Locale;
import java.util.concurrent.TimeoutException;

/**
 * 网关全局异常处理器
 * <p>
 * 用于捕获网关层的所有异常，包括：
 * - 路由匹配失败（404）
 * - Filter执行异常
 * - 下游服务调用异常（实例不可达 503、响应超时 504）
 * - 其他运行时异常（500）
 * <p>
 * 状态码必须按真实语义写：网关级故障要进 5xx 面板，不能伪装成 200。
 */
@Slf4j
@Order(-1)
@Component
public class GatewayGlobalExceptionHandler implements ErrorWebExceptionHandler {

	@Override
	public Mono<Void> handle(ServerWebExchange exchange, Throwable ex) {
		ServerHttpResponse response = exchange.getResponse();

		// 如果响应已经提交，直接返回
		if (response.isCommitted()) {
			return Mono.error(ex);
		}

		HttpStatusCode status = resolveStatus(ex);
		String path = exchange.getRequest().getPath().value();
		String method = String.valueOf(exchange.getRequest().getMethod());

		// 4xx 是调用方问题（扫描器扫不存在的路径也是 404），只 warn，不刷 error 日志、不带堆栈。
		// 5xx 才是网关自身/依赖故障，保留完整堆栈用于排查。
		// 注意：这里刻意不打印请求头 —— 里面是 Authorization / Cookie 原文，打到日志等于泄漏凭据。
		if (status.is5xxServerError()) {
			log.error("网关异常: status={}, method={}, path={}, type={}, message={}",
					status.value(), method, path, ex.getClass().getName(), ex.getMessage(), ex);
		} else {
			log.warn("网关请求错误: status={}, method={}, path={}, type={}",
					status.value(), method, path, ex.getClass().getSimpleName());
		}

		response.setStatusCode(status);
		response.getHeaders().setContentType(MediaType.APPLICATION_JSON);

		// code 与 HTTP 状态保持一致，排障时不用再对着日志反推；message 走固定文案，不透传异常细节。
		// WebFlux 不会自动填充 LocaleContextHolder，这里显式把 Accept-Language 解析出的 Locale 传进去
		Locale locale = exchange.getLocaleContext().getLocale();
		String message = status.is4xxClientError()
				? I18N.resolve(messageKeyOf4xx(status.value()), locale)
				: I18N.resolve(messageKeyOf5xx(status.value()), locale);
		String errorMessage = JsonUtil.toJson(Result.error(String.valueOf(status.value()), message));

		DataBufferFactory bufferFactory = response.bufferFactory();
		return response.writeWith(Mono.just(bufferFactory.wrap(errorMessage.getBytes())));
	}

	/**
	 * 把异常映射成真实 HTTP 状态。
	 * <p>
	 * {@link ResponseStatusException} 已自带语义（无路由 404、无可用实例 503 等），直接沿用；
	 * 其余按根因判断：连不上 → 503（依赖不可用，不是网关 bug）、超时 → 504、其他 → 500。
	 */
	private HttpStatusCode resolveStatus(Throwable ex) {
		if (ex instanceof ResponseStatusException rse) {
			return rse.getStatusCode();
		}
		Throwable root = rootCause(ex);
		if (root instanceof ConnectException || root instanceof UnresolvedAddressException) {
			return HttpStatus.SERVICE_UNAVAILABLE;
		}
		if (isTimeout(root)) {
			return HttpStatus.GATEWAY_TIMEOUT;
		}
		return HttpStatus.INTERNAL_SERVER_ERROR;
	}

	/** 取根因；cause 链自引用/成环时安全退出 */
	private static Throwable rootCause(Throwable ex) {
		Throwable current = ex;
		while (current.getCause() != null && current.getCause() != current) {
			current = current.getCause();
		}
		return current;
	}

	/**
	 * 超时判断。
	 * <p>
	 * reactor-netty 抛的是 {@code io.netty.handler.timeout.ReadTimeoutException}，它不是
	 * {@link TimeoutException} 的子类；这里用类名判断，避免为了一个 instanceof 硬依赖 netty 类型。
	 */
	private static boolean isTimeout(@Nullable Throwable ex) {
		if (ex instanceof TimeoutException) {
			return true;
		}
		return ex != null && "io.netty.handler.timeout.ReadTimeoutException".equals(ex.getClass().getName());
	}

	private static String messageKeyOf4xx(int status) {
		return switch (status) {
			case 404 -> BaseI18nKey.COMMON_NOT_FOUND;
			case 405 -> BaseI18nKey.COMMON_METHOD_NOT_ALLOWED;
			case 415 -> BaseI18nKey.COMMON_MEDIA_TYPE_NOT_SUPPORTED;
			case 429 -> BaseI18nKey.REQUEST_TOO_FAST;
			default -> BaseI18nKey.COMMON_INVALID_PARAM;
		};
	}

	/**
	 * 5xx 文案按状态分层：503 / 504 是「依赖暂时不行，重试可能成功」，
	 * 一律回「服务器内部错误」会让用户以为网关有 bug，也丢掉了「等会儿再试」这个唯一有用信息；
	 * 其余 5xx 才是真正需要人查的内部故障。
	 */
	private static String messageKeyOf5xx(int status) {
		return switch (status) {
			case 503 -> BaseI18nKey.COMMON_SERVICE_UNAVAILABLE;
			case 504 -> BaseI18nKey.COMMON_GATEWAY_TIMEOUT;
			default -> BaseI18nKey.COMMON_SERVER_ERROR;
		};
	}
}

package com.youyu.gateway.config;

import com.youyu.gateway.util.GatewayErrorWriter;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.webflux.error.ErrorWebExceptionHandler;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.ConnectException;
import java.nio.channels.UnresolvedAddressException;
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
 * 本类只负责「异常 → HTTP 状态 + 日志」，响应体的码/文案/序列化统一交给
 * {@link GatewayErrorWriter#write(ServerWebExchange, int)}（状态在码表里有协议级码就取码表的，没有才镜像状态值）。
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

		return GatewayErrorWriter.write(exchange, status.value());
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

}
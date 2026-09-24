package com.youyu.gateway.filter;

import java.util.concurrent.ThreadLocalRandom;

import com.alibaba.fastjson2.JSONObject;
import com.youyu.common.util.StringUtil;
import com.youyu.framework.context.UserInfo;
import com.youyu.framework.logging.rest.Logs;
import com.youyu.framework.context.web.util.TraceIdGenerator;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NullMarked;
import org.reactivestreams.Publisher;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.http.server.reactive.ServerHttpResponseDecorator;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Gateway 全局请求日志过滤器（响应式 WebFlux 版本）
 * <p>
 * 执行顺序：第一个执行（order = -99），在 JwtFilter 之前
 * <p>
 * 职责：
 * 1. 生成或获取 TraceId，设置到 MDC 和 exchange attributes
 * 2. 装饰响应，捕获响应状态码
 * 3. 记录请求日志（traceId + URL + method + headers + statusCode + 耗时）
 * 4. 从 exchange attributes 中获取用户信息（由 JwtFilter 设置）
 * 5. 支持采样率和慢请求阈值，慢请求（> threshold）即使未命中采样也会记录
 * <p>
 * 高性能设计：
 * <ul>
 *   <li>不读请求体 —— 不碰 request.getBody()，零直接内存占用，零 NettyRoutingFilter 冲突</li>
 *   <li>不读响应体 —— 响应 DataBuffer 原样透传，Netty 自行管理直接内存生命周期</li>
 *   <li>采样命中才构造 headersJson，避免无效开销</li>
 * </ul>
 * <p>
 * 配置项：
 * <ul>
 *   <li>{@code logging.request.enabled} — 是否启用日志，默认 true</li>
 *   <li>{@code logging.request.sample-rate} — 采样率 0.0~1.0，默认 1.0</li>
 *   <li>{@code logging.request.slow-threshold-ms} — 慢请求阈值（毫秒），默认 1000，
 *       超过此阈值的请求即使未命中采样也会记录日志</li>
 * </ul>
 */
@Slf4j
@Component
public class GatewayLogFilter implements GlobalFilter, Ordered {

	@Value("${spring.application.name}-${spring.profiles.active}")
	protected String appName;

	/**
	 * 是否启用请求日志
	 */
	@Value("${logging.request.enabled:true}")
	protected boolean enabled;

	/**
	 * 采样率（0.0-1.0），1.0 表示记录所有请求
	 */
	@Value("${logging.request.sample-rate:1.0}")
	protected double sampleRate;

	/**
	 * 慢请求阈值（毫秒），超过此值的请求即使未命中采样也会强制记录
	 */
	@Value("${logging.request.slow-threshold-ms:1000}")
	protected int slowThresholdMs;

	@PostConstruct
	void validateConfig() {
		if (sampleRate < 0.0 || sampleRate > 1.0) {
			log.warn("logging.request.sample-rate={} is out of [0.0, 1.0], clamping to valid range", sampleRate);
			sampleRate = Math.max(0.0, Math.min(1.0, sampleRate));
		}
		if (slowThresholdMs < 0) {
			log.warn("logging.request.slow-threshold-ms={} is negative, setting to 0 (disabled)", slowThresholdMs);
			slowThresholdMs = 0;
		}
	}

	@NullMarked
	@Override
	public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
		final long startTime = System.currentTimeMillis();
		final ServerHttpRequest request = exchange.getRequest();

		// 1. 生成或获取 TraceId相关
		String rootTraceId = request.getHeaders().getFirst(TraceIdGenerator.ROOT_TRACE_ID_HEADER);
		rootTraceId = StringUtil.isEmpty(rootTraceId) ? TraceIdGenerator.genRootTraceId() : TraceIdGenerator.parseRootTraceId(rootTraceId);
		final String fullTraceId = TraceIdGenerator.composeFullTraceId(rootTraceId, TraceIdGenerator.genSpanId());

		MDC.put(TraceIdGenerator.TRACE_ID, fullTraceId);
		exchange.getAttributes().put(TraceIdGenerator.TRACE_ID, fullTraceId);
		exchange.getAttributes().put(TraceIdGenerator.ROOT_TRACE_ID, rootTraceId);

		// 2. 检查是否启用（禁用时保留 TraceId 生成，供 JwtFilter 使用，但不记录日志）
		if (!enabled) {
			return chain.filter(exchange)
					.doFinally(_ -> MDC.clear());
		}

		// 3. 采样判断（使用 ThreadLocalRandom 避免高并发 CAS 竞争）
		final boolean sampled = sampleRate >= 1.0
				|| ThreadLocalRandom.current().nextDouble() < sampleRate;

		// 4. 装饰响应 —— 只捕获状态码，不读响应体（高性能）
		final Integer[] statusCodeRef = new Integer[1];

		ServerHttpResponse originalResponse = exchange.getResponse();
		String finalRootTraceId = rootTraceId;
		ServerHttpResponseDecorator decoratedResponse = new ServerHttpResponseDecorator(originalResponse) {
			@Override
			public Mono<Void> writeWith(Publisher<? extends DataBuffer> body) {
				// 在写 body 之前（headers 尚未 commit）设置 Yy-RootTrace-Id 响应头
				// 放在 writeWith 而非 filter 开头的原因：
				//   NettyRoutingFilter 会把下游响应的 headers 复制到 Gateway response，
				//   如果我们在 filter 开头 set，可能被 NettyRoutingFilter 的 putAll 覆盖。
				//   而 writeWith 在 NettyRoutingFilter 设置完 headers 之后、headers commit 之前执行，
				//   用 .set()（覆盖语义）确保 header 最终出现在响应里。
				// 同时 JwtFilter 在认证失败时也会直接调 response.writeWith()（不走 NettyRoutingFilter），
				// 这种路径也能保证 header 被带上。
				getHeaders().set(TraceIdGenerator.ROOT_TRACE_ID_HEADER, finalRootTraceId);
				captureStatusCode();
				if (body instanceof Flux) {
					return super.writeWith(((Flux<DataBuffer>) body).doOnNext(_ -> captureStatusCode()));
				}
				return super.writeWith(body);
			}

			@Override
			public Mono<Void> writeAndFlushWith(
					Publisher<? extends Publisher<? extends DataBuffer>> body) {
				// SSE 流式响应同样需要在 writeAndFlushWith 里 set
				getHeaders().set(TraceIdGenerator.ROOT_TRACE_ID_HEADER, finalRootTraceId);
				captureStatusCode();
				return writeWith(Flux.from(body).flatMapSequential(p -> p));
			}

			private void captureStatusCode() {
				if (statusCodeRef[0] == null && getStatusCode() != null) {
					statusCodeRef[0] = getStatusCode().value();
				}
			}
		};

		// 5. 执行过滤器链
		ServerWebExchange modifiedExchange = exchange.mutate()
				.response(decoratedResponse)
				.build();

		return chain.filter(modifiedExchange)
				.doFinally(_ -> MDC.clear())
				.doOnSuccess(_ -> {
					long useTimeMs = System.currentTimeMillis() - startTime;
					if (shouldLog(sampled, useTimeMs)) {
						logRequest(extractUserInfoFromAttributes(exchange),
								request, statusCodeRef[0], startTime, useTimeMs, fullTraceId, null);
					}
				})
				.doOnError(error -> {
					long useTimeMs = System.currentTimeMillis() - startTime;
					if (shouldLog(sampled, useTimeMs)) {
						Integer statusCode = statusCodeRef[0] != null ? statusCodeRef[0]
								: (decoratedResponse.getStatusCode() != null
										? decoratedResponse.getStatusCode().value() : 500);
						logRequest(extractUserInfoFromAttributes(exchange),
								request, statusCode, startTime, useTimeMs, fullTraceId, error);
					}
				});
	}

	/**
	 * 判断是否应该记录日志：采样命中 或 慢请求
	 */
	private boolean shouldLog(boolean sampled, long useTimeMs) {
		return sampled || useTimeMs > slowThresholdMs;
	}

	/**
	 * 记录请求日志（纯 header 模式，不记录 body）
	 */
	private void logRequest(UserInfo userInfo, ServerHttpRequest request,
							Integer statusCode, long startTime, long useTimeMs,
							String traceId, Throwable error) {
		try {
			String method = request.getMethod() != null ? request.getMethod().name() : "UNKNOWN";
			String uri = request.getURI().getPath();
			String clientIp = request.getRemoteAddress() != null
					? request.getRemoteAddress().getAddress().getHostAddress() : "unknown";

			JSONObject headersJson = buildHeadersJson(request.getHeaders());

			Logs.logJSON(
					userInfo != null ? userInfo.getUserId() : null,
					appName, method, uri, headersJson,
					null,              // 不记录请求体
					clientIp, startTime, useTimeMs,
					null,              // 不记录响应体
					statusCode != null ? statusCode : 200,
					traceId, error, null);
		} catch (Exception e) {
			log.error("Failed to log request", e);
		}
	}

	/**
	 * 构建请求头 JSON，过滤掉不必要的头
	 */
	private JSONObject buildHeadersJson(HttpHeaders headers) {
		JSONObject json = new JSONObject();
		headers.forEach((name, values) -> {
			if (shouldSkipHeader(name)) {
				return;
			}
			if (!values.isEmpty()) {
				json.put(name, values.getFirst());
			}
		});
		return json;
	}

	/**
	 * 判断是否跳过该请求头
	 */
	private boolean shouldSkipHeader(String name) {
		if (name.startsWith("sec-")) {
			return true;
		}
		if (name.startsWith("x-forwarded-") && !"x-forwarded-for".equals(name)) {
			return true;
		}
		return switch (name) {
			case "x-amzn-trace-id", "cf-ray", "cf-visitor", "prefer", "dnt", "priority" -> true;
			default -> false;
		};
	}

	/**
	 * 从 exchange attributes 中提取用户信息（由 JwtFilter 设置）
	 */
	private UserInfo extractUserInfoFromAttributes(ServerWebExchange exchange) {
		Object userInfoObj = exchange.getAttributes().get(UserInfo.JWT_USERINFO);
		if (userInfoObj instanceof UserInfo) {
			return (UserInfo) userInfoObj;
		}
		return null;
	}

	@Override
	public int getOrder() {
		return -99;
	}
}
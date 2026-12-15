package com.youyu.gateway.filter;

import com.youyu.auth.api.GateWayCheckUser;
import com.youyu.auth.api.JwtTokenProvider;
import com.youyu.common.i18n.I18N;
import com.youyu.common.util.StringUtil;
import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.context.UserInfo;
import com.youyu.framework.context.*;
import com.youyu.framework.context.web.util.TraceIdGenerator;
import com.youyu.common.model.Result;
import tools.jackson.core.JacksonException;
import com.youyu.common.util.JacksonJsonUtil;
import tools.jackson.databind.json.JsonMapper;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.List;

import static com.youyu.common.context.UserInfo.JWT_USERINFO;

/**
 * JWT 认证过滤器（全局过滤器）
 * <p>
 * 执行顺序：第二个执行（order = -1），在 GatewayLogFilter 之后
 * <p>
 * 职责：
 * 1. 解析 JWT Token（如果存在）
 * 2. 验证用户状态（Redis 检查是否被禁用、设备是否在线）
 * 3. 将 UserInfo 存入 exchange attributes（供后续 Filter 使用）
 * 4. 从 exchange attributes 获取 TraceId，与用户信息一起添加到请求头传递给下游服务
 * <p>
 * 注意：
 * - 如果请求中没有 Token，userInfo = null，直接放行（由 PermissionFilter 决定是否需要登录）
 * - 如果有 Token 但验证失败，返回 401 错误
 * - 如果用户被禁用或设备不在线，返回 403 错误
 * - MDC 由 GatewayLogFilter 管理，此 Filter 不负责清理
 */
@Slf4j
@Component
public class JwtFilter implements GlobalFilter, Ordered {

	private final JwtTokenProvider jwtTokenProvider;
	private final ReactiveStringRedisTemplate redisTemplate;
	private final JsonMapper objectMapper = JacksonJsonUtil.applyDefaults(JsonMapper.builder()).build();
	private final Counter expiredTokenCounter;
	private final Counter invalidTokenCounter;

	public JwtFilter(JwtTokenProvider jwtTokenProvider,
	                 ReactiveStringRedisTemplate redisTemplate,
	                 MeterRegistry meterRegistry) {
		this.jwtTokenProvider = jwtTokenProvider;
		this.redisTemplate = redisTemplate;
		this.expiredTokenCounter = Counter.builder("gateway.auth.failures")
				.tag("reason", "expired")
				.description("Access token 过期次数（前端会主动刷新，属于预期基线）")
				.register(meterRegistry);
		this.invalidTokenCounter = Counter.builder("gateway.auth.failures")
				.tag("reason", "invalid")
				.description("Token 无效/类型错误次数（签名错误、refresh 当 access 用等）")
				.register(meterRegistry);
	}

	@NullMarked
	@Override
	public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
		final ServerHttpRequest request = exchange.getRequest();

		// 1️⃣ 从 exchange attributes 获取 TraceId（由 GatewayLogFilter 设置）
		String fullTraceId = (String) exchange.getAttributes().get(TraceIdGenerator.TRACE_ID);
		String rootTraceId = (String) exchange.getAttributes().get(TraceIdGenerator.ROOT_TRACE_ID);
		if (StringUtil.isEmpty(fullTraceId)) {
			log.warn("TraceId not found in exchange attributes, this should not happen!");
			fullTraceId = "UNKNOWN";
			rootTraceId = "UNKNOWN";
		}

		final String finalRootTraceId = rootTraceId;
		final String finalFullTraceId = fullTraceId;

		// 2️⃣ 提取并解析 JWT Token（可选）
		final String token = extractToken(request);
		
		if (StringUtil.isEmpty(token)) {
			// 没有 Token：剥离客户端可能伪造的身份 header，只透传 TraceId
			final UserInfo userInfo = UserInfo.EMPTY;
			exchange.getAttributes().put(JWT_USERINFO, userInfo);

			final ServerHttpRequest modifiedRequest = buildDownstreamRequest(request, finalRootTraceId, userInfo);

			return chain.filter(exchange.mutate().request(modifiedRequest).build());
		}

		// 有 Token，需要验证
		try {
			// 验证 Token 签名和有效期
			final Claims claims = jwtTokenProvider.validateToken(token);
			// 业务接口只认 access token；refresh token 只能用于 /auth/sso/refresh
			if (!jwtTokenProvider.isAccessToken(claims)) {
				invalidTokenCounter.increment();
				return writeUnauthorizedResponse(exchange, BaseI18nKey.AUTH_TOKEN_INVALID);
			}
			final UserInfo userInfo = jwtTokenProvider.getUserInfo(claims);

			// 3️⃣ 验证用户状态（Redis 检查）
			List<String> checkRedisKeys = GateWayCheckUser.getCheckRedisKeys(userInfo);
			
			return redisTemplate.opsForValue().multiGet(checkRedisKeys)
					.flatMap(values -> {
						String checkRes = GateWayCheckUser.check4RedisValues(values);
						if (checkRes != null) {
							// 用户被禁用或设备不在线
							return writeForbiddenResponse(exchange, checkRes);
						}
						// 4️⃣ 将用户信息存入 attributes（供后续 Filter 使用）
						exchange.getAttributes().put(JWT_USERINFO, userInfo);

						// 5️⃣ 剥离伪造 header 后按 Token 重新注入 + 透传根 TraceId
						final ServerHttpRequest modifiedRequest = buildDownstreamRequest(request, finalRootTraceId, userInfo);

						return chain.filter(exchange.mutate().request(modifiedRequest).build());
					});

		} catch (ExpiredJwtException e) {
			// Token 过期：前端会主动刷新，属于预期路径。
			// 返回 HTTP 200 + 专用业务码，避免每 15 分钟一次的 401 污染 4xx 错误率；
			// 前端据此静默续期，不弹提示。
			expiredTokenCounter.increment();
			return writeTokenExpiredResponse(exchange, BaseI18nKey.AUTH_ACCESS_TOKEN_EXPIRED);
		} catch (Exception e) {
			// Token 无效
			invalidTokenCounter.increment();
			log.error("JWT Token 验证失败: {}", e.getMessage(), e);
			return writeUnauthorizedResponse(exchange, BaseI18nKey.AUTH_TOKEN_INVALID);
		}
	}

	/**
	 * 构造转发给下游服务的请求
	 * <p>
	 * <b>安全要点</b>：必须先无条件移除 {@link UserContextUtils#TRUSTED_HEADERS}
	 * 中的所有身份 header。客户端可以随意伪造 {@code YY-User-Id} /
	 * {@code YY-Merchant-Id} 等 header，若不剥离，下游 {@code UserContextUtils.extract}
	 * 会直接信任，等同于任意越权。剥离后再按 Token 内容重新注入，保证可信。
	 *
	 * @param request   原始请求
	 * @param rootTraceId 根链路追踪ID
	 * @param userInfo  由 Token 解析出的用户信息（未登录时为 {@link UserInfo#EMPTY}）
	 * @return 净化并注入身份信息后的请求
	 */
	private ServerHttpRequest buildDownstreamRequest(ServerHttpRequest request, String rootTraceId, UserInfo userInfo) {
		return request.mutate()
				.headers(headers -> {
					// 1. 剥离客户端伪造的身份 header
					for (String trusted : UserContextUtils.TRUSTED_HEADERS) {
						headers.remove(trusted);
					}
					// 2. 透传根 TraceId
					headers.set(TraceIdGenerator.ROOT_TRACE_ID_HEADER, rootTraceId);
					// 3. 按 Token 内容重新注入身份（空值一律不传，避免下游解析到 "null" 字符串）
					setIfPresent(headers, UserContextUtils.USER_ID_HEADER, userInfo.getUserId());
					setIfPresent(headers, UserContextUtils.SID_HEADER, userInfo.getSid());
					setIfPresent(headers, UserContextUtils.USER_TYPE_HEADER, userInfo.getUserType());
					setIfPresent(headers, UserContextUtils.USER_NAME_HEADER, userInfo.getUsername());
					setIfPresent(headers, UserContextUtils.USER_ROLES_HEADER, userInfo.getRoles());
					setIfPresent(headers, UserContextUtils.USER_ROLE_IDS_HEADER, userInfo.getRoleIds());
					setIfPresent(headers, UserContextUtils.DEVICE_ID_HEADER, userInfo.getDeviceId());
					// 商户维度：平台员工 merchantId 为 0，顾客为 null，均不受商户数据边界约束
					setIfPresent(headers, UserContextUtils.MERCHANT_ID_HEADER, userInfo.getMerchantId());
					if (userInfo.isOwnerAccount()) {
						headers.set(UserContextUtils.IS_OWNER_HEADER, Boolean.TRUE.toString());
					}
				})
				.build();
	}

	/**
	 * 值非空时才写入 header
	 */
	private static void setIfPresent(org.springframework.http.HttpHeaders headers, String name, @Nullable Object value) {
		if (value != null) {
			headers.set(name, String.valueOf(value));
		}
	}

	/**
	 * 从请求头中提取 Token
	 */
	private String extractToken(ServerHttpRequest request) {
		final String authorization = request.getHeaders().getFirst("Authorization");
		if (authorization != null && authorization.startsWith("Bearer ")) {
			return authorization.substring(7);
		}
		return null;
	}

	/**
	 * 写入未授权响应（401）
	 */
	private Mono<Void> writeUnauthorizedResponse(ServerWebExchange exchange, final String messageCode) {
		return writeErrorResponse(exchange, HttpStatus.UNAUTHORIZED, Result.UNAUTHORIZED, messageCode);
	}

	/**
	 * 写入 access token 过期响应（HTTP 200 + {@link Result#AUTH_ACCESS_TOKEN_EXPIRED}）
	 * <p>
	 * 过期属于会话生命周期的一部分，不是接口错误，不能进 4xx 错误率。
	 */
	private Mono<Void> writeTokenExpiredResponse(ServerWebExchange exchange, final String messageCode) {
		return writeErrorResponse(exchange, HttpStatus.OK, Result.AUTH_ACCESS_TOKEN_EXPIRED, messageCode);
	}

	/**
	 * 写入禁止访问响应（403）
	 */
	private Mono<Void> writeForbiddenResponse(ServerWebExchange exchange, String messageCode) {
		return writeErrorResponse(exchange, HttpStatus.FORBIDDEN, Result.FORBIDDEN, messageCode);
	}

	/**
	 * 写入错误响应
	 */
	private Mono<Void> writeErrorResponse(ServerWebExchange exchange, HttpStatus status, 
	                                      String code, String messageCode) {
		final ServerHttpResponse response = exchange.getResponse();
		response.setStatusCode(status);
		response.getHeaders().setContentType(MediaType.APPLICATION_JSON);

		// 使用 I18N 获取国际化消息（WebFlux 无 LocaleContextHolder，显式传 Accept-Language 解析出的 Locale）
		final String message = I18N.resolve(messageCode, exchange.getLocaleContext().getLocale());
		final Result<Void> result = Result.error(code, message);

		try {
			byte[] bytes = objectMapper.writeValueAsBytes(result);
			DataBuffer buffer = response.bufferFactory().wrap(bytes);
			return response.writeWith(Mono.just(buffer));
		} catch (JacksonException e) {
			log.error("序列化错误响应失败", e);
			return response.setComplete();
		}
	}

	@Override
	public int getOrder() {
		// 第二个执行，在 GatewayLogFilter 之后
		return -1;
	}
}
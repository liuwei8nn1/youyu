package com.youyu.framework.context.web.filter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

import com.alibaba.fastjson2.JSONObject;
import com.youyu.common.constant.ApiHeaderConstants;
import com.youyu.common.util.SensitiveDataUtil;
import com.youyu.common.context.UserInfo;
import com.youyu.framework.context.*;
import com.youyu.framework.context.web.util.*;
import com.youyu.framework.logging.rest.Logs;
import com.youyu.framework.web.request.CachedBodyHttpServletRequest;
import com.youyu.framework.web.request.RequestBodyCacheFilter;
import jakarta.annotation.PostConstruct;
import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;

/**
 * 全局的请求日志过滤器
 * <p>
 * 功能：
 * 1. 记录请求和响应日志
 * 2. 提取用户上下文信息
 * 3. 设置 TraceId 到 MDC（供 Log4j2 使用）
 * 4. 支持配置化开关和采样率
 * <p>
 * 注意：此 Filter 通过 base-starter 中的 RequestLoggingAutoConfiguration 自动注册
 */
public class GlobalLogFilter implements Filter {

	private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(GlobalLogFilter.class);

	@Value("${spring.application.name}-${spring.profiles.active}")
	protected String appName;

	/** 是否启用请求日志 */
	@Value("${logging.request.enabled:true}")
	protected boolean enabled;

	/** 采样率（0.0-1.0），1.0 表示记录所有请求 */
	@Value("${logging.request.sample-rate:1.0}")
	protected double sampleRate;

	/** 是否记录请求体 */
	@Value("${logging.request.body.enabled:false}")
	protected boolean bodyEnabled;

	/** 是否对请求体/请求头做敏感字段脱敏（脱敏是纯 CPU 开销，测试环境可关） */
	@Value("${logging.request.mask-enabled:true}")
	protected boolean maskEnabled;

	/** 慢请求阈值（毫秒），超过此值的请求即使未命中采样也会强制记录 */
	@Value("${logging.request.slow-threshold-ms:1000}")
	protected int slowThresholdMs;

	private static final String BODY_DISABLED = "[BODY DISABLED]";
	private static final String BODY_TOO_LARGE = "[BODY TOO LARGE]";
	private static final String BODY_MULTIPART = "[MULTIPART]";

	@PostConstruct
	void validateConfig() {
		if (sampleRate < 0.0 || sampleRate > 1.0) {
			org.slf4j.LoggerFactory.getLogger(getClass())
					.warn("logging.request.sample-rate={} is out of [0.0, 1.0], clamping to valid range", sampleRate);
			sampleRate = Math.max(0.0, Math.min(1.0, sampleRate));
		}
		if (slowThresholdMs < 0) {
			org.slf4j.LoggerFactory.getLogger(getClass())
					.warn("logging.request.slow-threshold-ms={} is negative, setting to 0 (disabled)", slowThresholdMs);
			slowThresholdMs = 0;
		}
	}

	@Override
	public void doFilter(ServletRequest req, ServletResponse resp, FilterChain chain) throws IOException, ServletException {
		final long startTime = System.currentTimeMillis();
		final HttpServletRequest request = (HttpServletRequest) req;
		final String uri = request.getRequestURI();

		// 判断是否跳过日志记录
		boolean skipLog = shouldSkipLog();

		// 提取用户信息并设置到 ThreadLocal
		final UserInfo userInfo = UserContextUtils.extractAndSet(request);
		final String fullTraceId = TraceIdGenerator.genFullTraceId(request);
		// 设置完整 TraceId 到 MDC（供 Log4j2 使用）
		MDC.put(TraceIdGenerator.TRACE_ID, fullTraceId);

		// 初始化日志上下文
		Logs.LogContext context = skipLog ? null : Logs.getContext(request);
		if (context != null) {
			context.init(request);
		}

		try {
			chain.doFilter(req, resp);
		} finally {
			long useTimeMs = System.currentTimeMillis() - startTime;
			if (!enabled) {
				cleanInfo();
			} else if (skipLog && useTimeMs <= slowThresholdMs) {
				cleanInfo();
			} else {
				if (context == null) {
					context = Logs.getContext(request);
					context.init(request);
				}
				logRequest(userInfo, request, (HttpServletResponse) resp, uri, startTime, useTimeMs, context, fullTraceId);
			}
		}
	}

	/**
	 * 判断是否应该跳过日志记录
	 */
	private boolean shouldSkipLog() {
		if (!enabled) {
			return true;
		}
		// 采样判断
		return sampleRate < 1.0 && ThreadLocalRandom.current().nextDouble() > sampleRate;
	}

	/**
	 * 对请求体字符串做敏感字段脱敏（JSON 形如 {@code "password":"xxx"}）。
	 * <p>
	 * 按字段名匹配常见敏感字段，值统一替换为 ******。仅在 {@code maskEnabled} 开启时生效。
	 */
	private String maskBody(String body) {
		if (!maskEnabled || body == null || body.isEmpty()) {
			return body;
		}
		// 匹配 JSON 中敏感字段的 "key":"value"（兼容有无空格、value 为字符串）
		String masked = body;
		for (String field : SENSITIVE_FIELDS) {
			masked = masked.replaceAll(
					"(?i)(\"" + field + "\"\\s*:\\s*)\"[^\"]*\"",
					"$1\"******\"");
		}
		return masked;
	}

	/**
	 * 对 query string 做敏感字段脱敏（形如 {@code token=xxx&a=1}）。
	 * <p>
	 * query 参数也常携带 token/secret 等敏感值，与 body 一样不能明文进日志。
	 */
	private String maskQuery(String query) {
		if (!maskEnabled || query == null || query.isEmpty()) {
			return query;
		}
		String masked = query;
		for (String field : SENSITIVE_FIELDS) {
			masked = masked.replaceAll(
					"(?i)(^|[?&])(" + field + ")=([^&]*)",
					"$1$2=******");
		}
		return masked;
	}

	/** 常见的敏感字段名（大小写不敏感匹配） */
	private static final String[] SENSITIVE_FIELDS = {
			"password", "pwd", "passwd", "oldPassword", "newPassword",
			"token", "accessToken", "refreshToken", "secret", "appSecret",
			"idCard", "idCardNo", "bankCard", "cardNo", "cvv", "cvc"
	};

	/**
	 * 记录请求日志
	 */
	private void logRequest(UserInfo userInfo, HttpServletRequest request, HttpServletResponse response, String uri, long startTime, long useTimeMs, Logs.LogContext context, String fullTraceId) {

		// 构建请求体
		String requestBody = buildRequestBody(request, context);

		// 过滤并构建请求头
		JSONObject headersJson = filterHeaders(request);

		// 格式化扩展信息
		Object ext = formatExtInfo(context.ext);

		// 获取响应状态码
		int statusCode = response.getStatus();

		// 记录日志
		Logs.logJSON(userInfo.getUserId(), appName, request.getMethod(),
				uri, headersJson, requestBody, ServletUtil.getClientIP(request),
				startTime, useTimeMs, context.response, statusCode, fullTraceId, context.exception, ext);

		// 清理上下文
		context.cleanUp();

		// 清理上下文信息
		cleanInfo();
	}

	/**
	 * 构建请求体字符串
	 * <p>
	 * body 来源优先级：
	 * <ol>
	 * <li>开关关闭 → {@code [BODY DISABLED]}</li>
	 * <li>multipart 上传 → {@code [MULTIPART]}（文件本体永不进日志）</li>
	 * <li>body 超限被缓存过滤器跳过 → {@code [BODY TOO LARGE]}</li>
	 * <li>请求被 {@code RequestBodyCacheFilter} 包装 → 输出缓存 body（脱敏后）</li>
	 * <li>未包装（form / GET / 缓存未开启）→ 参数 Map 输出</li>
	 * </ol>
	 */
	private String buildRequestBody(HttpServletRequest request, Logs.LogContext context) {
		// 如果禁用了 Body 日志
		if (!bodyEnabled) {
			return BODY_DISABLED;
		}

		String contentType = request.getContentType();
		if (contentType != null && contentType.toLowerCase(Locale.ROOT).startsWith("multipart/")) {
			return BODY_MULTIPART;
		}
		if (Boolean.TRUE.equals(request.getAttribute(RequestBodyCacheFilter.TOO_LARGE_ATTRIBUTE))) {
			return BODY_TOO_LARGE;
		}

		// 缓存过滤器包装过的请求：直接读缓存 body（JSON 类请求）
		if (request instanceof CachedBodyHttpServletRequest cached) {
			String body = maskBody(new String(cached.getCachedBody(), StandardCharsets.UTF_8));
			String queryString = request.getQueryString();
			if (!StringUtils.isEmpty(queryString)) {
				return "[Query]\n" + maskQuery(queryString) + "\n\n[Body]\n" + body;
			}
			return body;
		}

		Map<String, String[]> paramMap = request.getParameterMap();
		if (paramMap.isEmpty()) {
			return "";
		}

		// 构建参数字符串
		Logs.ParamAppender appender = context.paramAppender != null ? context.paramAppender : Logs.ParamAppender.DEFAULT;
		StringBuilder params = context.sb;
		boolean notFirst = false;

		for (Map.Entry<String, String[]> entry : paramMap.entrySet()) {
			String name = entry.getKey();
			String[] values = entry.getValue();

			if (notFirst) {
				params.append('\n');
			} else {
				notFirst = true;
			}

			appender.append(name, values, params, request);
		}

		return params.toString();
	}

	/**
	 * 过滤并构建请求头 JSON 对象
	 */
	private JSONObject filterHeaders(HttpServletRequest request) {
		JSONObject headersJson = new JSONObject();
		Enumeration<String> headerNames = request.getHeaderNames();

		while (headerNames.hasMoreElements()) {
			String name = headerNames.nextElement();

			// 跳过不需要的请求头
			if (shouldSkipHeader(name)) {
				continue;
			}

			String value = request.getHeader(name);
			// 敏感头脱敏：Authorization/Cookie 及 token/secret 等敏感头绝不进日志
			if (isSensitiveHeader(name)) {
				value = SensitiveDataUtil.secret(value);
			}
			headersJson.put(name, value);
		}

		return headersJson;
	}

	/**
	 * 判断请求头是否承载敏感信息，需要脱敏。
	 * <p>
	 * Authorization/Cookie 固定脱敏；其余头按敏感字段名（token、secret、password 等）模糊匹配，
	 * 覆盖 X-Access-Token、X-App-Secret 这类自定义敏感头。
	 */
	private boolean isSensitiveHeader(String name) {
		if ("authorization".equalsIgnoreCase(name) || "cookie".equalsIgnoreCase(name)
				|| ApiHeaderConstants.RESP_KEY.equalsIgnoreCase(name)) {
			return true;
		}
		String lower = name.toLowerCase(Locale.ROOT);
		for (String field : SENSITIVE_FIELDS) {
			if (lower.contains(field.toLowerCase(Locale.ROOT))) {
				return true;
			}
		}
		return false;
	}

	/**
	 * 判断是否应该跳过该请求头
	 */
	private boolean shouldSkipHeader(String name) {
		// 跳过 security 相关的头
		if (name.startsWith("sec-")) {
			return true;
		}

		// 跳过 x-forwarded-* 除了 x-forwarded-for
		if (name.startsWith("x-forwarded-") && !"x-forwarded-for".equals(name)) {
			return true;
		}

		// 跳过特定的头
		return switch (name) {
			case "x-amzn-trace-id" -> true; // AWS 负载均衡器跟踪 ID
			case "cf-ray" -> true;          // CF 跟踪ID
			case "cf-visitor" -> true;      // 固定值 {"scheme":"https"}
			case "prefer", "dnt", "priority" -> true;
			default -> false;
		};
	}

	/**
	 * 格式化扩展信息
	 */
	private Object formatExtInfo(Object ext) {
		return switch (ext) {
			case null -> null;
			case String[] array -> String.join(",", array);
			case Object[] array -> Arrays.toString(array);
			default -> ext.toString();
		};

	}

	/**
	 * 清理上下文信息
	 */
	private void cleanInfo() {
		MDC.clear();
		UserContextHolder.clear();
		// 商户号是单独存的一份，必须一起清，否则线程池复用会把上个请求的商户带下去
		MerchantContextHolder.clear();
	}

	/**
	 * 基于引用传递的原理修改底层 request.getParameterMap() 指定 key/name 的值
	 * <b>注意</b>：修改后，并不会影响 request.getParameter( name ) 的返回值（仍然返回原始值）
	 *
	 * @return 如果替换成功，则返回 true
	 */
	public static boolean replaceParameterMapValue(HttpServletRequest request, String name, String value) {
		for (Map.Entry<String, String[]> entry : request.getParameterMap().entrySet()) {
			if (name.equals(entry.getKey())) {
				entry.getValue()[0] = value;
				return true;
			}
		}
		return false;
	}

}
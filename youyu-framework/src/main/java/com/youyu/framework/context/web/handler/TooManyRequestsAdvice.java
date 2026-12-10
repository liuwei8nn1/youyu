package com.youyu.framework.context.web.handler;

import com.youyu.common.model.Result;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

/**
 * 把 body code 为 429 的响应提升为真实 HTTP 429。
 * <p>
 * 为什么需要它：{@code @SentinelResource} 的 blockHandler 签名必须和被保护的业务方法一致，
 * 只能返回业务对象（{@code Result}），没法往方法里注入 {@code HttpServletResponse}。
 * 与其让每个 blockHandler 各自反射去改状态，不如在这里统一兜一句——限流是传输层语义
 * （RFC 6585），不该只有本项目的 body 解析器认识。
 * <p>
 * 只处理 {@link Result#TOO_MANY_REQUESTS}，其他业务码保持「HTTP 200 + body code」的既有契约。
 */
@ControllerAdvice
public class TooManyRequestsAdvice implements ResponseBodyAdvice<Object> {

	/**
	 * 全部放行，实际判断在 {@link #beforeBodyWrite}：只对 body 里 code=429 的响应做处理。
	 */
	@Override
	public boolean supports(@NonNull MethodParameter returnType,
	                        @NonNull Class<? extends HttpMessageConverter<?>> converterType) {
		return true;
	}

	/**
	 * 所有响应都过一遍：不是 429 的直接原样返回，代价只是一次 instanceof + 字符串比较。
	 * <p>
	 * 注意：Spring 7 的 {@link ServerHttpResponse} 只暴露 {@code setStatusCode}，读不到当前值，
	 * 所以这里不做「仅当 200 才改」的判断——同一个 429 重复设置幂等；异常处理器已经设过 429 的
	 * 情况再设一次没有副作用。
	 */
	@Override
	public Object beforeBodyWrite(@Nullable Object body,
	                              @NonNull MethodParameter returnType,
	                              @NonNull MediaType selectedContentType,
	                              @NonNull Class<? extends HttpMessageConverter<?>> selectedConverterType,
	                              @NonNull ServerHttpRequest request,
	                              @NonNull ServerHttpResponse response) {
		if (body instanceof Result<?> result && Result.TOO_MANY_REQUESTS.equals(result.getCode())) {
			response.setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
		}
		return body;
	}
}

package com.youyu.framework.security.encrypt;

import com.youyu.common.constant.ApiHeaderConstants;
import com.youyu.common.model.Result;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

import java.util.Base64;

/**
 * 响应数据加密增强。
 * <p>
 * 触发优先级（enabled 总开关未关闭时）：
 * <ol>
 *   <li>{@code global=true}：所有 {@code Result.data} 一律加密；</li>
 *   <li>方法/类标注 {@link EncryptResponse}：加密；</li>
 *   <li>请求携带 {@code YY-Encrypt: 1} 头：加密（调试/灰度用，只做加法、不做减法）。</li>
 * </ol>
 * 加密在响应体序列化为 JSON 之前进行，将 {@code Result.data} 序列化为 JSON 字符串后做 AES-GCM 加密，
 * 回填为密文字符串。{@code code}/{@code message}/{@code ext}/{@code rootTraceId} 保持明文。
 * <p>
 * data 序列化通过 {@link DataJsonSerializer} 抽象完成：由 {@link ConverterBackedDataJsonSerializer}
 * 基于 {@code HttpMessageConverter} 接口复用响应转换器的真实序列化逻辑（与明文响应完全同源，
 * 日期格式、Long 精度、字段命名策略等天然一致）；全局替换序列化框架时自动跟随，本层无需改动。
 * <p>
 * data 为 null 时不加密（无敏感数据可保护），返回原样。
 */
@Slf4j
@ControllerAdvice
public class EncryptResponseBodyAdvice implements ResponseBodyAdvice<Object> {

	private final ResponseEncryptProperties properties;

	/** data 序列化器（跟随容器实际配置的 JSON 框架） */
	private final DataJsonSerializer serializer;

	public EncryptResponseBodyAdvice(ResponseEncryptProperties properties, DataJsonSerializer serializer) {
		this.properties = properties;
		this.serializer = serializer;
	}

	@Override
	public boolean supports(@NonNull MethodParameter returnType,
	                        @NonNull Class<? extends HttpMessageConverter<?>> converterType) {
		if (!properties.isEnabled()) {
			return false;
		}
		// 全局加密：一律处理
		if (properties.isGlobal()) {
			return true;
		}
		// 注解触发
		if (returnType.hasMethodAnnotation(EncryptResponse.class)
				|| (returnType.getContainingClass() != null
				&& returnType.getContainingClass().isAnnotationPresent(EncryptResponse.class))) {
			return true;
		}
		// 请求头触发（调试/灰度）
		return isEncryptRequested();
	}

	/**
	 * 判断当前请求是否携带 {@code YY-Encrypt: 1} 头。
	 * 通过 RequestContextHolder 获取当前请求上下文，非 Web 请求或获取失败时返回 false。
	 */
	private boolean isEncryptRequested() {
		ServletRequestAttributes attrs =
				(ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
		if (attrs == null) {
			return false;
		}
		String value = attrs.getRequest().getHeader(EncryptResponse.REQUEST_HEADER_NAME);
		return "1".equals(value);
	}

	/**
	 * 读取网关按请求方 appId 派生并注入的响应加密密钥。
	 * <p>
	 * 不存在（服务被内部直接调用、未经过网关）时返回 null，调用方据此跳过加密。
	 */
	private byte[] resolveInjectedKey(ServerHttpRequest request) {
		String encoded = request.getHeaders().getFirst(ApiHeaderConstants.RESP_KEY);
		if (encoded == null || encoded.isBlank()) {
			return null;
		}
		try {
			byte[] key = Base64.getDecoder().decode(encoded);
			if (key.length != 32) {
				log.warn("{} 长度非法（期望 32 字节），跳过响应加密", ApiHeaderConstants.RESP_KEY);
				return null;
			}
			return key;
		} catch (IllegalArgumentException e) {
			log.warn("{} 不是合法的 Base64，跳过响应加密", ApiHeaderConstants.RESP_KEY);
			return null;
		}
	}

	@Override
	public Object beforeBodyWrite(Object body, @NonNull MethodParameter returnType,
	                              @NonNull MediaType selectedContentType,
	                              @NonNull Class<? extends HttpMessageConverter<?>> selectedConverterType,
	                              @NonNull ServerHttpRequest request, @NonNull ServerHttpResponse response) {
		if (body == null) {
			return null;
		}
		// 只处理统一 Result 包装
		if (!(body instanceof Result<?> result)) {
			log.warn("命中响应加密的接口返回值非 Result 类型，跳过加密: {}", returnType.getMethod());
			return body;
		}
		Object data = result.getData();
		if (data == null) {
			return body;
		}
		// 密钥只来自网关验签后的注入；没有该头说明是内部直连调用，按约定不加密，
		// 避免用任何本地兜底密钥加密后导致客户端无法解密
		byte[] injectedKey = resolveInjectedKey(request);
		if (injectedKey == null) {
			log.warn("未获取到 {}，跳过响应加密: {}", ApiHeaderConstants.RESP_KEY, returnType.getMethod());
			return body;
		}
		// data 由与响应转换器同源的序列化器序列化为 JSON 后加密，回填为密文；前端解密后自行反序列化
		String json = serializer.serialize(data);
		String cipherText = AesEncryptor.encryptWithKey(injectedKey, json);
		// 加密后 data 类型由 T 变为 String，语义上类型已擦除，故用 raw 类型回填
		@SuppressWarnings({"rawtypes", "unchecked"})
		Result raw = result;
		raw.setData(cipherText);
		// 标记响应头，前端据此识别密文响应并解密
		response.getHeaders().set(EncryptResponse.HEADER_NAME, "1");
		return body;
	}
}

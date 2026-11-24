package com.youyu.framework.security.encrypt;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

import com.youyu.common.util.JacksonJsonUtil;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpOutputMessage;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter;

/**
 * 基于响应转换器本身的 data 序列化器：完全通过 {@link HttpMessageConverter} 抽象接口工作，
 * <b>不出现任何具体序列化框架的类名</b>。
 * <p>
 * 序列化方式与 MVC 写响应完全一致：遍历 {@link RequestMappingHandlerAdapter} 的转换器列表，
 * 用 {@link HttpMessageConverter#canWrite(Class, MediaType)} 找到能处理 data 的转换器，
 * 再调 {@link HttpMessageConverter#write(Object, MediaType, HttpOutputMessage)} 把 data 写进
 * 内存输出流，得到的字节就是该转换器真实序列化的 JSON —— Jackson 3、fastjson2
 * （{@code FastJsonHttpMessageConverter}）或未来任何以 {@code HttpMessageConverter} 形式接入的
 * 框架都自动生效，且其内部定制配置（如 dateFormat）也被一并跟随。
 * 全局替换序列化框架时本类零改动。
 * <p>
 * 转换器列表的获取延迟到首次序列化时执行并缓存：避免 bean 创建期依赖
 * {@code RequestMappingHandlerAdapter} 产生循环依赖（后者 afterPropertiesSet 时会收集
 * ControllerAdvice，而本类正是 advice 的依赖）。
 */
public class ConverterBackedDataJsonSerializer implements DataJsonSerializer {

	private final ObjectProvider<RequestMappingHandlerAdapter> adapterProvider;

	private final ReentrantLock lock = new ReentrantLock();

	private volatile List<HttpMessageConverter<?>> converters;

	public ConverterBackedDataJsonSerializer(ObjectProvider<RequestMappingHandlerAdapter> adapterProvider) {
		this.adapterProvider = adapterProvider;
	}

	@Override
	public String serialize(Object data) {
		List<HttpMessageConverter<?>> list = converters;
		if (list == null) {
			lock.lock();
			try {
				if (converters == null) {
					converters = resolveConverters();
				}
				list = converters;
			} finally {
				lock.unlock();
			}
		}
		return serializeWith(data, list);
	}

	/**
	 * 取响应转换器列表（首次调用时 MVC 已就绪）；拿不到 adapter 时返回 null，
	 * 序列化时兜底 {@link JacksonJsonUtil}（与 MVC 主路径同为 Jackson 3，输出格式一致）。
	 */
	private List<HttpMessageConverter<?>> resolveConverters() {
		RequestMappingHandlerAdapter adapter = adapterProvider.getIfAvailable();
		return adapter != null ? adapter.getMessageConverters() : null;
	}

	/**
	 * 按响应转换器的真实序列化逻辑写出 JSON。
	 */
	private String serializeWith(Object data, List<HttpMessageConverter<?>> list) {
		if (list == null) {
			return JacksonJsonUtil.toJson(data);
		}
		for (HttpMessageConverter<?> converter : list) {
			if (!converter.canWrite(data.getClass(), MediaType.APPLICATION_JSON)) {
				continue;
			}
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			try {
				// 转换器列表在运行期类型固定，通配符泛型仅是编译期擦除，cast 安全
				@SuppressWarnings({"unchecked", "rawtypes"})
				HttpMessageConverter<Object> raw = (HttpMessageConverter<Object>) converter;
				raw.write(data, MediaType.APPLICATION_JSON, new HttpOutputMessage() {
					@Override
					public OutputStream getBody() {
						return out;
					}

					@Override
					public HttpHeaders getHeaders() {
						return new HttpHeaders();
					}
				});
			} catch (IOException e) {
				throw new IllegalStateException("响应 data 序列化失败", e);
			}
			return out.toString(StandardCharsets.UTF_8);
		}
		// 没有任何转换器能处理（理论上不会发生）：兜底 JacksonJsonUtil，与主路径同源
		return JacksonJsonUtil.toJson(data);
	}
}

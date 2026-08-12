package com.youyu.common.util;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.ser.FilterProvider;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.fasterxml.jackson.datatype.jsr310.ser.LocalDateTimeSerializer;

/**
 * 基于 Jackson 的 JSON 工具类
 * <p>
 * 与 {@link JsonUtil}(基于 FastJSON2) 的方法对齐，用于在安全敏感场景下替代 FastJSON2。
 * 默认行为对齐 FastJSON2：不输出 null 字段、忽略未知属性、LocalDateTime 使用 yyyy-MM-dd HH:mm:ss 格式。
 * ObjectMapper 为静态单例，线程安全。
 * <p>
 * 注意：{@link com.fasterxml.jackson.core.type.TypeReference} 与 FastJSON2 的 TypeReference 包名不同，
 * 迁移调用方时需调整 import。
 *
 * @author demo
 */
public abstract class JacksonJsonUtil {

	private static final DateTimeFormatter LOCAL_DATE_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

	private static final ObjectMapper MAPPER = new ObjectMapper();

	static {
		JavaTimeModule javaTimeModule = new JavaTimeModule();
		javaTimeModule.addSerializer(LocalDateTime.class, new LocalDateTimeSerializer(LOCAL_DATE_TIME_FORMAT));
		javaTimeModule.addDeserializer(LocalDateTime.class, new JsonDeserializer<>() {
			@Override
			public LocalDateTime deserialize(JsonParser p, DeserializationContext ctxt) throws IOException {
				String text = p.getText();
				try {
					return LocalDateTime.parse(text, LOCAL_DATE_TIME_FORMAT);
				} catch (DateTimeParseException e) {
					return LocalDateTime.parse(text);
				}
			}
		});
		MAPPER.registerModule(javaTimeModule);
		MAPPER.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
		MAPPER.disable(SerializationFeature.FAIL_ON_EMPTY_BEANS);
		MAPPER.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
		MAPPER.setDefaultPropertyInclusion(JsonInclude.Include.NON_NULL);
	}

	/**
	 * 将对象序列化为 JSON 字符串
	 *
	 * @param object 要序列化的对象
	 * @return JSON 字符串，如果对象为 null 则返回 null
	 */
	public static String toJson(Object object) {
		if (object == null) {
			return null;
		}
		try {
			return MAPPER.writeValueAsString(object);
		} catch (JsonProcessingException e) {
			throw new RuntimeException("对象序列化为 JSON 失败: " + object.getClass().getName(), e);
		}
	}

	/**
	 * 将对象序列化为格式化的 JSON 字符串（带缩进）
	 *
	 * @param object 要序列化的对象
	 * @return 格式化后的 JSON 字符串
	 */
	public static String toPrettyJson(Object object) {
		if (object == null) {
			return null;
		}
		try {
			return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(object);
		} catch (JsonProcessingException e) {
			throw new RuntimeException("对象序列化为 JSON 失败: " + object.getClass().getName(), e);
		}
	}

	/**
	 * 将对象序列化为 JSON 字符串（排除指定字段）
	 * 用于控制哪些字段被序列化，例如隐藏敏感信息
	 *
	 * @param object 要序列化的对象
	 * @param excludeFields 要排除的字段名
	 * @return JSON 字符串
	 * <p>
	 * 使用示例：
	 * <pre>{@code
	 * // 隐藏密码字段
	 * String json = JacksonJsonUtil.toJsonWithFilter(user, "password");
	 * }</pre>
	 */
	public static String toJsonWithFilter(Object object, String... excludeFields) {
		if (object == null) {
			return null;
		}
		JsonNode node = MAPPER.valueToTree(object);
		if (node instanceof ObjectNode objectNode) {
			for (String field : excludeFields) {
				objectNode.remove(field);
			}
		}
		try {
			return MAPPER.writeValueAsString(node);
		} catch (JsonProcessingException e) {
			throw new RuntimeException("对象序列化为 JSON 失败: " + object.getClass().getName(), e);
		}
	}

	/**
	 * 将对象序列化为 JSON 字符串（支持自定义过滤器）
	 * 需配合类上的 {@code @JsonFilter} 注解使用
	 *
	 * @param object 要序列化的对象
	 * @param filterProvider Jackson 过滤器提供者
	 * @return JSON 字符串
	 */
	public static String toJsonWithFilter(Object object, FilterProvider filterProvider) {
		if (object == null) {
			return null;
		}
		try {
			return MAPPER.writer(filterProvider).writeValueAsString(object);
		} catch (JsonProcessingException e) {
			throw new RuntimeException("对象序列化为 JSON 失败: " + object.getClass().getName(), e);
		}
	}

	/**
	 * 将 JSON 字符串反序列化为指定类型
	 *
	 * @param json JSON 字符串
	 * @param clazz 目标类型
	 * @param <T> 泛型类型
	 * @return 反序列化后的对象，如果 json 为 null 或空则返回 null
	 */
	public static <T> T fromJson(String json, Class<T> clazz) {
		if (json == null || json.isEmpty()) {
			return null;
		}
		try {
			return MAPPER.readValue(json, clazz);
		} catch (IOException e) {
			throw new RuntimeException("JSON 反序列化失败, 目标类型: " + clazz.getName(), e);
		}
	}

	/**
	 * 将 JSON 字符串反序列化为指定泛型类型
	 * 用于处理复杂的泛型类型，如 List<User>、Map<String, Object> 等
	 *
	 * @param json JSON 字符串
	 * @param typeReference 包含泛型信息的类型引用（com.fasterxml.jackson.core.type.TypeReference）
	 * @param <T> 泛型类型
	 * @return 反序列化后的对象
	 * <p>
	 * 使用示例：
	 * <pre>{@code
	 * List<User> users = JacksonJsonUtil.fromJson(jsonString, new TypeReference<List<User>>() {});
	 * }</pre>
	 */
	public static <T> T fromJson(String json, TypeReference<T> typeReference) {
		if (json == null || json.isEmpty()) {
			return null;
		}
		try {
			return MAPPER.readValue(json, typeReference);
		} catch (IOException e) {
			throw new RuntimeException("JSON 反序列化失败, 目标类型: " + typeReference.getType(), e);
		}
	}

	/**
	 * 将 JSON 字符串转换为 List
	 *
	 * @param json JSON 数组字符串
	 * @param clazz 元素类型
	 * @param <T> 元素泛型类型
	 * @return 对象列表，如果 json 为 null 或空则返回空列表
	 */
	public static <T> List<T> toList(String json, Class<T> clazz) {
		if (json == null || json.isEmpty()) {
			return List.of();
		}
		try {
			return MAPPER.readValue(json, MAPPER.getTypeFactory().constructCollectionType(List.class, clazz));
		} catch (IOException e) {
			throw new RuntimeException("JSON 反序列化失败, 目标类型: List<" + clazz.getName() + ">", e);
		}
	}

	/**
	 * 将 JSON 字符串转换为 Map
	 *
	 * @param json JSON 对象字符串
	 * @return Map 对象，如果 json 为 null 或空则返回空 Map
	 */
	public static Map<String, Object> toMap(String json) {
		if (json == null || json.isEmpty()) {
			return Map.of();
		}
		try {
			return MAPPER.readValue(json, new TypeReference<>() {
			});
		} catch (IOException e) {
			throw new RuntimeException("JSON 反序列化为 Map 失败", e);
		}
	}

	/**
	 * 将 JSON 字符串解析为 ObjectNode
	 *
	 * @param json JSON 对象字符串
	 * @return ObjectNode 对象，如果 json 为 null、空或非对象类型则返回 null
	 */
	public static ObjectNode parseObjectNode(String json) {
		if (json == null || json.isEmpty()) {
			return null;
		}
		try {
			JsonNode node = MAPPER.readTree(json);
			if (node instanceof ObjectNode objectNode) {
				return objectNode;
			}
			return null;
		} catch (IOException e) {
			throw new RuntimeException("JSON 解析失败", e);
		}
	}

	/**
	 * 将 JSON 字符串解析为 ArrayNode
	 *
	 * @param json JSON 数组字符串
	 * @return ArrayNode 对象，如果 json 为 null、空或非数组类型则返回 null
	 */
	public static ArrayNode parseArrayNode(String json) {
		if (json == null || json.isEmpty()) {
			return null;
		}
		try {
			JsonNode node = MAPPER.readTree(json);
			if (node instanceof ArrayNode arrayNode) {
				return arrayNode;
			}
			return null;
		} catch (IOException e) {
			throw new RuntimeException("JSON 解析失败", e);
		}
	}

	/**
	 * 检查字符串是否为合法的 JSON 格式
	 *
	 * @param json 待检查的字符串
	 * @return true 表示是合法 JSON，false 表示不是
	 */
	public static boolean isValidJson(String json) {
		if (json == null || json.isEmpty()) {
			return false;
		}
		try {
			MAPPER.readTree(json);
			return true;
		} catch (IOException e) {
			return false;
		}
	}

	/**
	 * 将对象转换为 ObjectNode
	 *
	 * @param object 源对象
	 * @return ObjectNode 对象，如果对象为 null 或无法转换为对象类型则返回 null
	 */
	public static ObjectNode toObjectNode(Object object) {
		if (object == null) {
			return null;
		}
		if (object instanceof ObjectNode objectNode) {
			return objectNode;
		}
		JsonNode node = MAPPER.valueToTree(object);
		if (node instanceof ObjectNode objectNode) {
			return objectNode;
		}
		return null;
	}

	/**
	 * 通过 JSON 序列化/反序列化实现对象的深拷贝
	 *
	 * @param object 要克隆的对象
	 * @param clazz 目标类型
	 * @param <T> 泛型类型
	 * @return 克隆后的对象
	 */
	public static <T> T deepClone(T object, Class<T> clazz) {
		if (object == null) {
			return null;
		}
		String json = toJson(object);
		return fromJson(json, clazz);
	}

	/**
	 * 获取 JSON 字符串的字节数组（UTF-8 编码）
	 *
	 * @param object 要序列化的对象
	 * @return UTF-8 编码的字节数组
	 */
	public static byte[] toJsonBytes(Object object) {
		if (object == null) {
			return null;
		}
		try {
			return MAPPER.writeValueAsBytes(object);
		} catch (JsonProcessingException e) {
			throw new RuntimeException("对象序列化为 JSON 失败: " + object.getClass().getName(), e);
		}
	}

	/**
	 * 将 JSON 字节数组反序列化为对象
	 *
	 * @param bytes JSON 字节数组
	 * @param clazz 目标类型
	 * @param <T> 泛型类型
	 * @return 反序列化后的对象
	 */
	public static <T> T fromJsonBytes(byte[] bytes, Class<T> clazz) {
		if (bytes == null || bytes.length == 0) {
			return null;
		}
		try {
			return MAPPER.readValue(bytes, clazz);
		} catch (IOException e) {
			throw new RuntimeException("JSON 反序列化失败, 目标类型: " + clazz.getName(), e);
		}
	}

	/**
	 * 合并多个对象为一个 JSON 对象
	 * 后面的对象会覆盖前面对象中相同的键
	 *
	 * @param objects 要合并的对象数组
	 * @return 合并后的 JSON 字符串
	 */
	public static String merge(Object... objects) {
		if (objects == null || objects.length == 0) {
			return "{}";
		}
		ObjectNode merged = MAPPER.createObjectNode();
		for (Object obj : objects) {
			if (obj != null) {
				JsonNode node = MAPPER.valueToTree(obj);
				if (node instanceof ObjectNode objectNode) {
					merged.setAll(objectNode);
				}
			}
		}
		return merged.toString();
	}
}

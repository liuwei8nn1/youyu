package com.youyu.framework.model;

import java.util.*;
import java.util.function.Supplier;

import com.youyu.common.enums.ValueEnum;
import com.youyu.common.util.StringUtil;

/**
 * 枚举白名单注册表
 * <p>
 * 用于管理端下拉、状态翻译等场景，将「枚举白名单注册 + 国际化 + 按 key 过滤」统一封装。
 * 各服务构建完成后即不可变、线程安全，随后即可用 {@link #options} 按需输出。
 *
 * <pre>{@code
 * EnumRegistry registry = EnumRegistry.builder()
 *         .register(Locale.CHINA, "MenuType", MenuType.values())
 *         .register(Locale.ENGLISH, "MenuType", MenuType.values())
 *         .build();
 * Map<String, List<EnumOption>> map = registry.options("MenuType", locale);
 * }</pre>
 *
 * @author LiuWei
 * @since 2026/10/30
 */
public final class EnumRegistry {

	private static Locale DEFAULT_LOCALE = Locale.SIMPLIFIED_CHINESE;

	/** Locale -> (枚举 key -> 元数据构建器) */
	private final Map<Locale, Map<String, Supplier<List<EnumOption>>>> registry;

	private EnumRegistry(Map<Locale, Map<String, Supplier<List<EnumOption>>>> registry) {
		this.registry = registry;
	}

	public static Builder builder() {
		return new Builder();
	}

	public static final class Builder {
		private final Map<Locale, Map<String, Supplier<List<EnumOption>>>> registry = new LinkedHashMap<>();

		/**
		 * 注册一个枚举白名单项
		 * <p>
		 * 便捷方法：内部自动把枚举常量转成 {@link EnumOption} 列表并包装为 {@link Supplier}。
		 *
		 * @param locale 目标语言
		 * @param key    对外暴露的枚举 key
		 * @param values 枚举常量
		 */
		public Builder register(Locale locale, String key, ValueEnum<?, ?>... values) {
			return register(locale, key, () -> EnumOption.toOptions(Arrays.asList(values), locale));
		}

		/**
		 * 注册一个白名单项（通用形式）
		 * <p>
		 * 支持枚举之外的自定义选项列表，提供了更大的扩展性。
		 * 选项的国际化由调用方自行处理。
		 *
		 * @param locale   目标语言
		 * @param key      对外暴露的 key
		 * @param supplier 元数据列表构建器
		 */
		public Builder register(Locale locale, String key, Supplier<List<EnumOption>> supplier) {
			registry.computeIfAbsent(locale, l -> new LinkedHashMap<>()).put(key, supplier);
			return this;
		}

		/**
		 * 构建不可变注册表
		 */
		public EnumRegistry build() {
			Map<Locale, Map<String, Supplier<List<EnumOption>>>> frozen = new LinkedHashMap<>();
			for (Map.Entry<Locale, Map<String, Supplier<List<EnumOption>>>> entry : registry.entrySet()) {
				frozen.put(entry.getKey(), Collections.unmodifiableMap(entry.getValue()));
			}
			return new EnumRegistry(Collections.unmodifiableMap(frozen));
		}
	}

	/**
	 * 按 key 输出已注册枚举的元数据列表
	 *
	 * @param types  以逗号分隔的枚举 key，为空/空白时输出本注册表全部项
	 * @param locale 目标语言，未注册时降级到默认语言
	 * @return key -> 枚举元数据列表
	 */
	public Map<String, List<EnumOption>> options(String types, Locale locale) {
		Map<String, Supplier<List<EnumOption>>> meta = registry.get(locale);
		if (meta == null) {
			meta = registry.get(DEFAULT_LOCALE);
		}
		if (meta == null) {
			return Map.of();
		}
		if (StringUtil.isBlank(types)) {
			return optionsAll(meta);
		}
		Map<String, List<EnumOption>> result = new LinkedHashMap<>();
		for (String key : StringUtil.splitAsStringList(types, ',')) {
			Supplier<List<EnumOption>> supplier = meta.get(key);
			if (supplier != null) {
				result.put(key, supplier.get());
			}
		}
		return result;
	}

	private static Map<String, List<EnumOption>> optionsAll(Map<String, Supplier<List<EnumOption>>> meta) {
		Map<String, List<EnumOption>> result = new LinkedHashMap<>();
		meta.forEach((key, supplier) -> result.put(key, supplier.get()));
		return result;
	}
}
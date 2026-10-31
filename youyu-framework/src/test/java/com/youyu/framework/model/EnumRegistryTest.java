package com.youyu.framework.model;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.youyu.common.enums.ValueEnum;
import com.youyu.common.i18n.I18N;
import com.youyu.framework.context.LabelI18nProxy;
import com.youyu.framework.context.ValueProxy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link EnumRegistry} / {@link EnumOption} 单元测试
 * <p>
 * 守枚举白名单对外的输出契约：key 过滤、默认语言降级、name/value/label 三元组，
 * 以及 {@link LabelI18nProxy} 枚举走国际化取 label。
 */
class EnumRegistryTest {

	private static final Locale ZH = Locale.SIMPLIFIED_CHINESE;
	private static final Locale EN = Locale.ENGLISH;

	@BeforeEach
	void initMessageSource() {
		StaticMessageSource source = new StaticMessageSource();
		source.addMessage("demo.on", ZH, "开启");
		source.addMessage("demo.off", ZH, "关闭");
		source.addMessage("demo.on", EN, "On");
		I18N.messageSource = source;
	}

	@AfterEach
	void clearMessageSource() {
		I18N.messageSource = null;
	}

	@Test
	@DisplayName("按 key 输出枚举元数据：name/value/label 与枚举声明顺序一致")
	void shouldOutputRegisteredOptions() {
		EnumRegistry registry = EnumRegistry.builder()
				.register(ZH, "DemoStatus", DemoStatus.values())
				.build();

		Map<String, List<EnumOption>> result = registry.options("DemoStatus", ZH);

		assertEquals(List.of("DemoStatus"), List.copyOf(result.keySet()));
		assertEquals(List.of(
				new EnumOption("ENABLED", 1, "启用"),
				new EnumOption("DISABLED", 0, "禁用")), result.get("DemoStatus"));
	}

	@Test
	@DisplayName("未注册的语言降级到默认语言（简体中文）")
	void shouldFallbackToDefaultLocale() {
		EnumRegistry registry = EnumRegistry.builder()
				.register(ZH, "DemoStatus", DemoStatus.values())
				.build();

		Map<String, List<EnumOption>> result = registry.options("DemoStatus", EN);

		assertEquals("启用", result.get("DemoStatus").get(0).label());
	}

	@Test
	@DisplayName("types 为空/空白时输出全部已注册枚举，且保持注册顺序")
	void shouldReturnAllWhenTypesBlank() {
		EnumRegistry registry = buildRegistry();

		assertEquals(List.of("DemoStatus", "DemoI18n"), List.copyOf(registry.options(null, ZH).keySet()));
		assertEquals(List.of("DemoStatus", "DemoI18n"), List.copyOf(registry.options("  ", ZH).keySet()));
	}

	@Test
	@DisplayName("未注册的 key 直接忽略，不影响同一请求中已注册的 key")
	void shouldIgnoreUnknownKey() {
		EnumRegistry registry = buildRegistry();

		assertTrue(registry.options("NotExists", ZH).isEmpty());
		assertEquals(List.of("DemoStatus"),
				List.copyOf(registry.options("NotExists,DemoStatus", ZH).keySet()));
	}

	@Test
	@DisplayName("通用 Supplier 注册：可输出枚举之外的自定义选项")
	void shouldOutputCustomOptions() {
		EnumRegistry registry = EnumRegistry.builder()
				.register(ZH, "Custom", () -> List.of(new EnumOption("A", 9, "自定义")))
				.build();

		assertEquals(List.of(new EnumOption("A", 9, "自定义")), registry.options("Custom", ZH).get("Custom"));
	}

	@Test
	@DisplayName("LabelI18nProxy 枚举按国际化 code 翻译 label，而非使用字面量")
	void shouldTranslateLabelI18nProxy() {
		EnumRegistry registry = EnumRegistry.builder()
				.register(ZH, "DemoI18n", DemoI18n.values())
				.build();

		assertEquals(List.of(
				new EnumOption("ON", 1, "开启"),
				new EnumOption("OFF", 0, "关闭")), registry.options("DemoI18n", ZH).get("DemoI18n"));
	}

	private EnumRegistry buildRegistry() {
		return EnumRegistry.builder()
				.register(ZH, "DemoStatus", DemoStatus.values())
				.register(ZH, "DemoI18n", DemoI18n.values())
				.build();
	}

	private enum DemoStatus implements ValueEnum<DemoStatus, Integer> {
		ENABLED(1, "启用"),
		DISABLED(0, "禁用");

		private final Integer value;
		private final String label;

		DemoStatus(Integer value, String label) {
			this.value = value;
			this.label = label;
		}

		@Override
		public Integer getValue() {
			return value;
		}

		@Override
		public String getLabel() {
			return label;
		}
	}

	private enum DemoI18n implements LabelI18nProxy<DemoI18n, Integer> {
		ON(1, "demo.on"),
		OFF(0, "demo.off");

		private final ValueProxy<DemoI18n, Integer> proxy;

		DemoI18n(Integer value, String code) {
			this.proxy = new ValueProxy<>(this, value, code);
		}

		@Override
		public ValueProxy<DemoI18n, Integer> getProxy() {
			return proxy;
		}
	}
}

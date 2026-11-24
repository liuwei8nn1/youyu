package com.youyu.common.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.alibaba.fastjson2.annotation.JSONField;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.junit.Test;

/**
 * 注解兼容性验证：FastJSON2 与 Jackson 3 并存时，注解该写哪一套。
 * <p>
 * 结论（本类即证据）：
 * <ul>
 *   <li>FastJSON2 识别 Jackson 注解（{@code @JsonIgnore}、{@code @JsonProperty}）</li>
 *   <li>Jackson 3 <b>不识别</b> {@code @JSONField}，且反序列化时静默跳过、不报错</li>
 * </ul>
 * 因此项目约定：<b>DTO 注解一律只写 Jackson 那一套</b>，两个库都能正确识别；
 * 禁止新增 {@code @JSONField}，否则在 HTTP / MQ 通道上会静默丢字段或泄露字段。
 * <p>
 * 注意：{@code @JSONField} 在 FastJSON2 独有的能力（如 {@code format}）没有 Jackson 等价物时，
 * 必须同时补上 Jackson 注解，不能让某一个通道「看得懂、另一个看不懂」。
 */
public class JsonAnnotationCompatTest {

	/**
	 * 同时挂两套注解的样本，用来看每个库各自识别哪些
	 */
	public static class Annotated {

		@JSONField(name = "user_name")
		public String userName = "x";

		@JSONField(serialize = false)
		public String fastJsonHidden = "fast";

		@JsonIgnore
		public String jacksonHidden = "jack";

		@JsonProperty("jack_name")
		public String jacksonRenamed = "y";

	}

	// ========== 序列化 ==========

	@Test
	public void fastjson2_honorsBothAnnotationSets() {
		String json = JsonUtil.toJson(new Annotated());

		// @JSONField 自身生效
		assertTrue(json.contains("\"user_name\""));
		assertFalse(json.contains("fastJsonHidden"));

		// Jackson 注解也生效：FastJSON2 内置兼容 Jackson 注解
		assertTrue(json.contains("\"jack_name\""));
		assertFalse(json.contains("jacksonHidden"));
	}

	@Test
	public void jackson_honorsOnlyJacksonAnnotations() {
		String json = JacksonJsonUtil.toJson(new Annotated());

		assertTrue(json.contains("\"jack_name\""));
		assertFalse(json.contains("jacksonHidden"));

		// 关键差异：Jackson 完全不识别 @JSONField
		assertTrue(json.contains("\"userName\""));
		assertFalse(json.contains("\"user_name\""));
		// serialize = false 同样被忽略，敏感字段会被写出去
		assertTrue(json.contains("fastJsonHidden"));
	}

	// ========== 反序列化 ==========

	@Test
	public void jackson_deserialize_silentlyIgnoresJsonFieldName() {
		// 不抛异常，字段保持默认值 —— 这个「静默」正是必须统一注解的原因
		Annotated bean = JacksonJsonUtil.fromJson("{\"user_name\":\"u\"}", Annotated.class);
		assertEquals("x", bean.userName);
	}

	@Test
	public void fastjson2_deserialize_honorsJacksonAnnotations() {
		Annotated bean = JsonUtil.fromJson("{\"jack_name\":\"j\"}", Annotated.class);
		assertEquals("j", bean.jacksonRenamed);
	}

	// ========== 只写 Jackson 注解时，两个库结果完全一致 ==========

	@Test
	public void jacksonOnlyAnnotations_bothLibrariesAgree() {
		String json = JacksonJsonUtil.toJson(new JacksonOnly());

		assertEquals(json, JsonUtil.toJson(new JacksonOnly()));
		assertTrue(json.contains("\"jack_name\""));
		assertFalse(json.contains("hidden"));
	}

	/**
	 * 只挂 Jackson 注解的样本：这就是项目推荐的写法
	 */
	public static class JacksonOnly {

		@JsonProperty("jack_name")
		public String renamed = "y";

		@JsonIgnore
		public String hidden = "h";

	}

}

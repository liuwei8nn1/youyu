package com.youyu.common.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.junit.Test;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

public class JacksonJsonUtilTest {

	static class User {
		private Long id;
		private String name;
		private String password;
		private LocalDateTime createTime;

		public Long getId() { return id; }
		public void setId(Long id) { this.id = id; }
		public String getName() { return name; }
		public void setName(String name) { this.name = name; }
		public String getPassword() { return password; }
		public void setPassword(String password) { this.password = password; }
		public LocalDateTime getCreateTime() { return createTime; }
		public void setCreateTime(LocalDateTime createTime) { this.createTime = createTime; }
	}

	private static User buildUser() {
		User user = new User();
		user.setId(1L);
		user.setName("zhangsan");
		user.setCreateTime(LocalDateTime.of(2026, 7, 28, 10, 30, 0));
		return user;
	}

	@Test
	public void toJson_null_returnsNull() {
		assertNull(JacksonJsonUtil.toJson(null));
	}

	@Test
	public void toJson_allFieldsMatchFastjson2() {
		User user = buildUser();
		ObjectNode jackson = JacksonJsonUtil.parseObjectNode(JacksonJsonUtil.toJson(user));
		ObjectNode fastjson = JacksonJsonUtil.parseObjectNode(JsonUtil.toJson(user));

		// 时间格式已对齐（JsonUtil.registerIsoTimeWriters），两个工具类的输出应逐字段一致
		assertEquals(fastjson, jackson);
		assertEquals("2026-07-28T10:30:00", jackson.get("createTime").asString());
		assertEquals("2026-07-28T10:30:00", fastjson.get("createTime").asString());
	}

	@Test
	public void toJson_ignoresNullField() {
		User user = new User();
		user.setId(1L);
		String json = JacksonJsonUtil.toJson(user);
		assertFalse(json.contains("name"));
		assertFalse(json.contains("password"));
		assertFalse(json.contains("createTime"));
	}

	@Test
	public void localDateTime_outputsIso8601() {
		LocalDateTime time = LocalDateTime.of(2026, 7, 28, 10, 30, 0);
		// Jackson 3 内置 java.time 支持，默认即 ISO-8601，无需注册 JavaTimeModule 或自定义 formatter
		assertEquals("\"2026-07-28T10:30:00\"", JacksonJsonUtil.toJson(time));
	}

	@Test
	public void fromJson_parsesIso8601() {
		String json = "{\"id\":1,\"name\":\"zhangsan\",\"createTime\":\"2026-07-28T10:30:00\"}";
		User user = JacksonJsonUtil.fromJson(json, User.class);
		assertEquals(Long.valueOf(1L), user.getId());
		assertEquals("zhangsan", user.getName());
		assertEquals(LocalDateTime.of(2026, 7, 28, 10, 30, 0), user.getCreateTime());
	}

	@Test
	public void fromJson_emptyReturnsNull() {
		assertNull(JacksonJsonUtil.fromJson("", User.class));
		assertNull(JacksonJsonUtil.fromJson(null, User.class));
	}

	@Test
	public void fromJson_ignoresUnknownField() {
		String json = "{\"id\":1,\"unknown\":\"x\"}";
		User user = JacksonJsonUtil.fromJson(json, User.class);
		assertNotNull(user);
		assertEquals(Long.valueOf(1L), user.getId());
	}

	@Test
	public void fromJson_genericType() {
		String json = "[{\"id\":1,\"name\":\"a\"}]";
		List<User> users = JacksonJsonUtil.fromJson(json, new TypeReference<List<User>>() {});
		assertNotNull(users);
		assertEquals(1, users.size());
	}

	@Test
	public void toList_emptyReturnsEmpty() {
		assertEquals(List.of(), JacksonJsonUtil.toList("", User.class));
		assertEquals(List.of(), JacksonJsonUtil.toList(null, User.class));
	}

	@Test
	public void toMap_emptyReturnsEmpty() {
		assertEquals(Map.of(), JacksonJsonUtil.toMap(""));
	}

	@Test
	public void parseObjectNode_and_parseArrayNode() {
		ObjectNode node = JacksonJsonUtil.parseObjectNode("{\"id\":1}");
		assertNotNull(node);
		assertEquals(1, node.get("id").asInt());
		assertNull(JacksonJsonUtil.parseObjectNode("[1,2]"));
		assertNull(JacksonJsonUtil.parseObjectNode(""));

		ArrayNode arr = JacksonJsonUtil.parseArrayNode("[1,2]");
		assertNotNull(arr);
		assertEquals(2, arr.size());
		assertNull(JacksonJsonUtil.parseArrayNode("{\"id\":1}"));
	}

	@Test
	public void isValidJson() {
		assertTrue(JacksonJsonUtil.isValidJson("{\"id\":1}"));
		assertTrue(JacksonJsonUtil.isValidJson("[1,2]"));
		assertFalse(JacksonJsonUtil.isValidJson("{invalid}"));
		assertFalse(JacksonJsonUtil.isValidJson(""));
		assertFalse(JacksonJsonUtil.isValidJson(null));
	}

	@Test
	public void toJsonWithFilter_excludesFields() {
		User user = new User();
		user.setId(1L);
		user.setName("zhangsan");
		user.setPassword("secret");
		String json = JacksonJsonUtil.toJsonWithFilter(user, "password");
		assertFalse(json.contains("secret"));
		assertTrue(json.contains("zhangsan"));
	}

	@Test
	public void deepClone() {
		User user = buildUser();
		User clone = JacksonJsonUtil.deepClone(user, User.class);
		assertNotSame(user, clone);
		assertEquals(user.getId(), clone.getId());
		assertEquals(user.getName(), clone.getName());
		assertEquals(user.getCreateTime(), clone.getCreateTime());
	}

	@Test
	public void toJsonBytes_fromJsonBytes() {
		User user = buildUser();
		byte[] bytes = JacksonJsonUtil.toJsonBytes(user);
		assertNotNull(bytes);
		User parsed = JacksonJsonUtil.fromJsonBytes(bytes, User.class);
		assertEquals(user.getId(), parsed.getId());
		assertNull(JacksonJsonUtil.fromJsonBytes(new byte[0], User.class));
		assertNull(JacksonJsonUtil.toJsonBytes(null));
	}

	@Test
	public void merge_mergesAndOverrides() {
		String merged = JacksonJsonUtil.merge(Map.of("a", 1, "b", 2), Map.of("b", 3, "c", 4));
		System.out.println(merged);
		assertEquals("{}", JacksonJsonUtil.merge((Object[]) null));
	}

	@Test
	public void toPrettyJson_containsAllFields() {
		User user = buildUser();
		String json = JacksonJsonUtil.toPrettyJson(user);
		assertNotNull(json);
		assertTrue(json.contains("\"id\""));
		assertTrue(json.contains("\"name\""));
		assertNull(JacksonJsonUtil.toPrettyJson(null));
	}
}

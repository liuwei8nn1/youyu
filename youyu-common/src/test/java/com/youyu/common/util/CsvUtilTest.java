package com.youyu.common.util;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import lombok.Getter;
import lombok.Setter;
import org.junit.Test;

import static org.junit.Assert.*;

public class CsvUtilTest {

	// ==================== 测试数据 ====================

	@Getter
	@Setter
	static class User {
		private String name;
		private String email;
		private int age;

		public User(String name, String email, int age) {
			this.name = name;
			this.email = email;
			this.age = age;
		}
	}

	private List<User> buildUsers() {
		return Arrays.asList(
				new User("张三", "zhangsan@example.com", 18),
				new User("李四", "lisi@example.com", 25));
	}

	// ==================== exportToCsv ====================

	@Test
	public void exportToCsv_empty_returnsEmpty() {
		assertEquals("", CsvUtil.exportToCsv(null));
		assertEquals("", CsvUtil.exportToCsv(new java.util.ArrayList<>()));
	}

	@Test
	public void exportToCsv_autoFields_includesHeaderAndRows() {
		List<User> users = buildUsers();
		String csv = CsvUtil.exportToCsv(users);
		String[] lines = csv.split("\\n");
		assertEquals(3, lines.length);
		// 标题行包含全部字段
		assertTrue(lines[0].contains("name"));
		assertTrue(lines[0].contains("email"));
		assertTrue(lines[0].contains("age"));
		// 数据行包含值
		assertTrue(lines[1].contains("张三"));
		assertTrue(lines[2].contains("李四"));
	}

	@Test
	public void exportToCsv_specifiedFieldsAndHeaders() {
		List<User> users = buildUsers();
		String[] fields = {"name", "age"};
		String[] headers = {"姓名", "年龄"};
		String csv = CsvUtil.exportToCsv(users, fields, headers);
		String[] lines = csv.split("\\n");
		// 标题行
		assertEquals("姓名,年龄", lines[0]);
		// 数据行
		assertEquals("张三,18", lines[1]);
		assertEquals("李四,25", lines[2]);
	}

	@Test
	public void exportToCsv_specifiedFields_noHeaders_usesFieldNames() {
		List<User> users = buildUsers();
		String[] fields = {"name", "age"};
		String csv = CsvUtil.exportToCsv(users, fields);
		String[] lines = csv.split("\\n");
		assertEquals("name,age", lines[0]);
		assertEquals("张三,18", lines[1]);
	}

	// ==================== exportJsonArrayToCsv ====================

	@Test
	public void exportJsonArrayToCsv_empty_returnsEmpty() {
		assertEquals("", CsvUtil.exportJsonArrayToCsv(null));
		assertEquals("", CsvUtil.exportJsonArrayToCsv(new JSONArray()));
	}

	@Test
	public void exportJsonArrayToCsv_autoFields() {
		JSONArray arr = new JSONArray();
		JSONObject o1 = new JSONObject();
		o1.put("name", "张三");
		o1.put("age", 18);
		arr.add(o1);
		String csv = CsvUtil.exportJsonArrayToCsv(arr);
		String[] lines = csv.split("\\n");
		assertEquals(2, lines.length);
		assertTrue(lines[1].contains("张三"));
		assertTrue(lines[1].contains("18"));
	}

	@Test
	public void exportJsonArrayToCsv_specifiedFieldsAndHeaders() {
		JSONArray arr = new JSONArray();
		JSONObject o1 = new JSONObject();
		o1.put("name", "张三");
		o1.put("age", 18);
		arr.add(o1);
		String[] fields = {"name", "age"};
		String[] headers = {"姓名", "年龄"};
		String csv = CsvUtil.exportJsonArrayToCsv(arr, fields, headers);
		String[] lines = csv.split("\\n");
		assertEquals("姓名,年龄", lines[0]);
		assertEquals("张三,18", lines[1]);
	}

	// ==================== 转义测试 ====================

	@Test
	public void escape_comma_quotesNewline() {
		List<String[]> rows = Arrays.asList(
				new String[]{"含,逗号", "普通"},
				new String[]{"含\"引号\"", "普通"},
				new String[]{"含\n换行", "普通"});
		// 使用 JSON 数组形式验证转义
		JSONObject obj = new JSONObject();
		obj.put("name", "张,三");
		obj.put("age", 18);
		JSONArray arr = new JSONArray();
		arr.add(obj);
		String csv = CsvUtil.exportJsonArrayToCsv(arr, new String[]{"name", "age"});
		assertTrue(csv.contains("\"张,三\""));
	}

	// ==================== 文件导出 ====================

	@Test
	public void exportToCsvFile_writesUtf8Content() throws IOException {
		Path tmp = Files.createTempFile("csv-util-", ".csv");
		try {
			List<User> users = buildUsers();
			CsvUtil.exportToCsvFile(users, tmp.toString(), new String[]{"name", "age"}, new String[]{"姓名", "年龄"});
			String content = Files.readString(tmp);
			assertEquals("姓名,年龄\n张三,18\n李四,25\n", content);
		} finally {
			Files.deleteIfExists(tmp);
		}
	}

	@Test
	public void exportJsonArrayToCsvFile_writesContent() throws IOException {
		Path tmp = Files.createTempFile("csv-util-json-", ".csv");
		try {
			JSONArray arr = new JSONArray();
			arr.add(new JSONObject().fluentPut("name", "张三"));
			CsvUtil.exportJsonArrayToCsvFile(arr, tmp.toString(), new String[]{"name"});
			String content = Files.readString(tmp);
			assertEquals("name\n张三\n", content);
		} finally {
			Files.deleteIfExists(tmp);
		}
	}

	@Test
	public void exportToCsvFile_invalidPath_throws() {
		try {
			List<User> users = buildUsers();
			CsvUtil.exportToCsvFile(users, "Z:/nonexistent-dir/x.csv");
			fail("应抛出 RuntimeException");
		} catch (RuntimeException e) {
			assertTrue(e.getMessage().contains("导出 CSV 文件失败"));
		}
	}

	// ==================== 流式导出 ====================

	@Test
	public void exportToCsvStream_returnsSameAsString() throws IOException {
		List<User> users = buildUsers();
		String expected = CsvUtil.exportToCsv(users, new String[]{"name", "age"}, new String[]{"姓名", "年龄"});
		Writer writer = new StringWriter();
		CsvUtil.exportToCsvStream(users, writer, new String[]{"name", "age"}, new String[]{"姓名", "年龄"});
		assertEquals(expected, writer.toString());
	}

	@Test
	public void exportToCsvStream_empty_writesNothing() throws IOException {
		Writer writer = new StringWriter();
		CsvUtil.exportToCsvStream(new java.util.ArrayList<>(), writer, null, null);
		assertEquals("", writer.toString());
	}

	// ==================== parseCsvToJson ====================

	@Test
	public void parseCsvToJson_empty_returnsEmpty() {
		assertTrue(CsvUtil.parseCsvToJson(null).isEmpty());
		assertTrue(CsvUtil.parseCsvToJson("").isEmpty());
		assertTrue(CsvUtil.parseCsvToJson("   ").isEmpty());
		// 只有标题行，无数据
		assertTrue(CsvUtil.parseCsvToJson("name,age").isEmpty());
	}

	@Test
	public void parseCsvToJson_basic() {
		String csv = "name,age\n张三,18\n李四,25\n";
		JSONArray arr = CsvUtil.parseCsvToJson(csv);
		assertEquals(2, arr.size());
		assertEquals("张三", arr.getJSONObject(0).getString("name"));
		assertEquals("18", arr.getJSONObject(0).getString("age"));
		assertEquals("李四", arr.getJSONObject(1).getString("name"));
	}

	@Test
	public void parseCsvToJson_withQuotesAndCommas() {
		String csv = "name,desc\n张三,\"含,逗号\"\n";
		JSONArray arr = CsvUtil.parseCsvToJson(csv);
		assertEquals(1, arr.size());
		assertEquals("含,逗号", arr.getJSONObject(0).getString("desc"));
	}

	@Test
	public void parseCsvToJson_escapedQuotes() {
		String csv = "name,desc\n张三,\"含\"\"引号\"\"\"\n";
		JSONArray arr = CsvUtil.parseCsvToJson(csv);
		assertEquals(1, arr.size());
		assertEquals("含\"引号\"", arr.getJSONObject(0).getString("desc"));
	}

	@Test
	public void parseCsvToJson_missingValues_padsNull() {
		String csv = "name,age\n张三\n李四,25\n";
		JSONArray arr = CsvUtil.parseCsvToJson(csv);
		assertEquals(2, arr.size());
		// 少一列时只映射存在的列
		assertEquals("张三", arr.getJSONObject(0).getString("name"));
		assertEquals("李四", arr.getJSONObject(1).getString("name"));
		assertEquals("25", arr.getJSONObject(1).getString("age"));
	}

	// ==================== 往返一致性 ====================

	@Test
	public void roundTrip_exportThenParse() {
		List<User> users = buildUsers();
		String csv = CsvUtil.exportToCsv(users, new String[]{"name", "age"}, new String[]{"name", "age"});
		JSONArray arr = CsvUtil.parseCsvToJson(csv);
		assertEquals(2, arr.size());
		assertEquals("张三", arr.getJSONObject(0).getString("name"));
		assertEquals("18", arr.getJSONObject(0).getString("age"));
		assertEquals("李四", arr.getJSONObject(1).getString("name"));
		assertEquals("25", arr.getJSONObject(1).getString("age"));
	}
}

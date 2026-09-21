package com.youyu.framework.mq.compensation.infrastructure.persistence.repository;

import com.youyu.framework.mq.compensation.domain.model.MessageCompensationRecord;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * JdbcMessageCompensationRepository 单元测试
 * <p>
 * 测试重点：拼接进 SQL 的表名必须校验；并发防重依赖的更新语句必须带状态条件。
 * 全部 Mock {@link JdbcTemplate}，不连数据库。
 */
class JdbcMessageCompensationRepositoryTest {

	private static final String TABLE = "yy_mq_message_compensation";

	// ==================== 表名校验 ====================

	/** 场景：表名会直接拼进 SQL，非法字符必须在构造阶段就失败 */
	@Test
	void constructor_illegalTableName_shouldFailFast() {
		JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);

		for (String tableName : List.of("", "mq order", "t; DROP TABLE user", "补偿表", "a-b")) {
			IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
					() -> new JdbcMessageCompensationRepository(jdbcTemplate, tableName),
					"表名应被拒绝: " + tableName);
			assertTrue(ex.getMessage().contains(tableName), "异常信息应包含非法表名，便于定位配置项");
		}
	}

	/** 场景：null 表名（配置漏写且默认值被显式置空）同样拒绝 */
	@Test
	void constructor_nullTableName_shouldFailFast() {
		JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);

		assertThrows(IllegalArgumentException.class,
				() -> new JdbcMessageCompensationRepository(jdbcTemplate, null));
	}

	/** 场景：正常表名（含下划线、数字）不受影响；反引号也不允许，避免成为注入通道 */
	@Test
	void constructor_normalTableName_shouldPass() {
		JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);

		assertDoesNotThrow(() -> new JdbcMessageCompensationRepository(jdbcTemplate, TABLE));
		assertDoesNotThrow(() -> new JdbcMessageCompensationRepository(jdbcTemplate, "mq_compensation_2"));
		assertThrows(IllegalArgumentException.class,
				() -> new JdbcMessageCompensationRepository(jdbcTemplate, "`" + TABLE + "`"));
	}

	// ==================== 乐观抢占 ====================

	/** 场景：影响行数为 1 → 抢占成功，且 UPDATE 必须带状态条件 */
	@Test
	void markAsProcessing_oneRowUpdated_shouldReturnTrueAndGuardStatus() {
		JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
		when(jdbcTemplate.update(anyString(), any(Object[].class))).thenReturn(1);
		JdbcMessageCompensationRepository repository =
				new JdbcMessageCompensationRepository(jdbcTemplate, TABLE);

		assertTrue(repository.markAsProcessing(7L, MessageCompensationRecord.STATUS_PENDING));

		ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
		verify(jdbcTemplate).update(sqlCaptor.capture(), any(Object[].class));
		assertTrue(sqlCaptor.getValue().contains("WHERE id = ? AND status = ?"),
				"缺少状态条件就无法防并发，实际 SQL: " + sqlCaptor.getValue());
	}

	/** 场景：影响行数为 0（已被其他实例改成处理中）→ 必须返回 false 让上层跳过 */
	@Test
	void markAsProcessing_noRowUpdated_shouldReturnFalse() {
		JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
		when(jdbcTemplate.update(anyString(), any(Object[].class))).thenReturn(0);
		JdbcMessageCompensationRepository repository =
				new JdbcMessageCompensationRepository(jdbcTemplate, TABLE);

		assertFalse(repository.markAsProcessing(7L, MessageCompensationRecord.STATUS_PENDING));
	}

	// ==================== 人工重置 ====================

	/** 场景：重置失败记录时，UPDATE 也要带上 status 条件，避免洗掉并发中已变化的记录 */
	@Test
	void requeueFailed_shouldGuardStatusOnUpdate() {
		JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
		when(jdbcTemplate.queryForList(anyString(), eq(Long.class), any(Object[].class)))
				.thenReturn(List.of(1L, 2L));
		when(jdbcTemplate.update(anyString(), any(Object[].class))).thenReturn(2);
		JdbcMessageCompensationRepository repository =
				new JdbcMessageCompensationRepository(jdbcTemplate, TABLE);

		assertEquals(2, repository.requeueFailed(100));

		ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
		verify(jdbcTemplate).update(sqlCaptor.capture(), any(Object[].class));
		assertTrue(sqlCaptor.getValue().contains("AND status = ?"),
				"重置语句必须带状态守卫，实际 SQL: " + sqlCaptor.getValue());
	}

	/** 场景：没有失败记录 → 不应产生 UPDATE */
	@Test
	void requeueFailed_noRecords_shouldSkipUpdate() {
		JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
		when(jdbcTemplate.queryForList(anyString(), eq(Long.class), any(Object[].class)))
				.thenReturn(List.of());
		JdbcMessageCompensationRepository repository =
				new JdbcMessageCompensationRepository(jdbcTemplate, TABLE);

		assertEquals(0, repository.requeueFailed(100));

		verify(jdbcTemplate, never()).update(anyString(), any(Object[].class));
	}

	// ==================== 按 messageId 查询 ====================

	/** 场景：结果必须确定 —— 按主键升序取最早一条，而不是依赖数据库返回顺序 */
	@SuppressWarnings("unchecked")
	@Test
	void findByMessageId_shouldOrderByDeterministically() {
		JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
		MessageCompensationRecord record = MessageCompensationRecord.create(
				"msg-001", "order-topic", "timeout", "{}", 3);
		when(jdbcTemplate.query(anyString(), any(RowMapper.class), any(Object[].class)))
				.thenReturn(List.of(record));
		JdbcMessageCompensationRepository repository =
				new JdbcMessageCompensationRepository(jdbcTemplate, TABLE);

		assertSame(record, repository.findByMessageId("msg-001"));

		ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
		verify(jdbcTemplate).query(sqlCaptor.capture(), any(RowMapper.class), any(Object[].class));
		assertTrue(sqlCaptor.getValue().contains("ORDER BY id ASC LIMIT 1"),
				"查询应保证结果确定，实际 SQL: " + sqlCaptor.getValue());
	}

	@SuppressWarnings("unchecked")
	@Test
	void findByMessageId_noRecord_shouldReturnNull() {
		JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
		when(jdbcTemplate.query(anyString(), any(RowMapper.class), any(Object[].class)))
				.thenReturn(List.of());
		JdbcMessageCompensationRepository repository =
				new JdbcMessageCompensationRepository(jdbcTemplate, TABLE);

		assertNull(repository.findByMessageId("msg-missing"));
	}
}

package com.youyu.framework.mq.compensation.infrastructure.persistence.repository;

import java.util.List;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.youyu.framework.mq.compensation.domain.model.MessageCompensationRecord;
import com.youyu.framework.mq.compensation.infrastructure.persistence.entity.MessageCompensationDO;
import com.youyu.framework.mq.compensation.infrastructure.persistence.mapper.MessageCompensationMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * MybatisMessageCompensationRepository 单元测试
 * <p>
 * 测试重点：并发防重依赖的更新必须带状态条件（否则同一消息会被重发两次）；
 * messageId 查询结果必须确定（按主键升序取最早一条）。
 * 全部 Mock {@link MessageCompensationMapper}，不连数据库。
 */
class MybatisMessageCompensationRepositoryTest {

	private final MessageCompensationMapper mapper = mock(MessageCompensationMapper.class);
	private final MybatisMessageCompensationRepository repository =
			new MybatisMessageCompensationRepository(mapper);

	@Test
	void saveCopiesGeneratedIdForAfterCommitClaim() {
		var record = new MessageCompensationRecord();
		when(mapper.insert(any(MessageCompensationDO.class))).thenAnswer(call -> {
			call.getArgument(0, MessageCompensationDO.class).setId(42L);
			return 1;
		});
		repository.save(record);
		assertEquals(42L, record.getId());
	}

	@Test
	void saveRejectsMissingRowOrGeneratedId() {
		when(mapper.insert(any(MessageCompensationDO.class))).thenReturn(0, 1);
		assertThrows(IllegalStateException.class, () -> repository.save(new MessageCompensationRecord()));
		assertThrows(IllegalStateException.class, () -> repository.save(new MessageCompensationRecord()));
	}

	// ==================== 乐观抢占 ====================

	/** 场景：影响行数为 1 → 抢占成功，且 UPDATE 必须带状态条件 */
	@Test
	void markAsProcessing_oneRowUpdated_shouldReturnTrueAndGuardStatus() {
		when(mapper.update(isNull(), any(Wrapper.class))).thenReturn(1);

		assertTrue(repository.markAsProcessing(7L, MessageCompensationRecord.STATUS_PENDING));

		@SuppressWarnings({"unchecked", "rawtypes"})
		final ArgumentCaptor<UpdateWrapper<MessageCompensationDO>> wrapperCaptor =
				ArgumentCaptor.forClass(UpdateWrapper.class);
		verify(mapper).update(isNull(), wrapperCaptor.capture());
		String where = wrapperCaptor.getValue().getSqlSegment();
		assertTrue(where.contains("id ="), "UPDATE 应按 id 定位，实际 WHERE: " + where);
		assertTrue(where.contains("status ="), "缺少状态条件就无法防并发，实际 WHERE: " + where);
	}

	/** 场景：影响行数为 0（已被其他实例改成处理中）→ 必须返回 false 让上层跳过 */
	@Test
	void markAsProcessing_noRowUpdated_shouldReturnFalse() {
		when(mapper.update(isNull(), any(Wrapper.class))).thenReturn(0);

		assertFalse(repository.markAsProcessing(7L, MessageCompensationRecord.STATUS_PENDING));
	}

	// ==================== 人工重置 ====================

	/** 场景：重置失败记录时，UPDATE 也要带上 status 条件，避免洗掉并发中已变化的记录 */
	@Test
	void requeueFailed_shouldGuardStatusOnUpdate() {
		stubSelectIds(List.of(1L, 2L));
		when(mapper.update(isNull(), any(Wrapper.class))).thenReturn(2);

		assertEquals(2, repository.requeueFailed(100));

		@SuppressWarnings({"unchecked", "rawtypes"})
		final ArgumentCaptor<UpdateWrapper<MessageCompensationDO>> wrapperCaptor =
				ArgumentCaptor.forClass(UpdateWrapper.class);
		verify(mapper).update(isNull(), wrapperCaptor.capture());
		String where = wrapperCaptor.getValue().getSqlSegment();
		assertTrue(where.contains("IN ("), "重置语句应按查询到的 id 批量更新，实际 WHERE: " + where);
		assertTrue(where.contains("status ="), "重置语句必须带状态守卫，实际 WHERE: " + where);
	}

	/** 场景：没有失败记录 → 不应产生 UPDATE */
	@Test
	void requeueFailed_noRecords_shouldSkipUpdate() {
		stubSelectIds(List.of());

		assertEquals(0, repository.requeueFailed(100));

		verify(mapper, never()).update(isNull(), any(Wrapper.class));
	}

	// ==================== 按 messageId 查询 ====================

	/** 场景：结果必须确定 —— 按主键升序取最早一条，而不是依赖数据库返回顺序 */
	@Test
	void findByMessageId_shouldOrderByDeterministically() {
		MessageCompensationDO recordDO = new MessageCompensationDO();
		recordDO.setId(5L);
		recordDO.setMessageId("msg-001");
		when(mapper.selectOne(any(Wrapper.class), anyBoolean())).thenReturn(recordDO);

		MessageCompensationRecord record = repository.findByMessageId("msg-001");

		assertEquals("msg-001", record.getMessageId());
		ArgumentCaptor<Wrapper<MessageCompensationDO>> wrapperCaptor = ArgumentCaptor.forClass(Wrapper.class);
		verify(mapper).selectOne(wrapperCaptor.capture(), anyBoolean());
		assertTrue(wrapperCaptor.getValue().getSqlSegment().contains("ORDER BY id ASC"),
				"查询应保证结果确定，实际 SQL: " + wrapperCaptor.getValue().getSqlSegment());
	}

	@Test
	void findByMessageId_noRecord_shouldReturnNull() {
		when(mapper.selectOne(any(Wrapper.class), anyBoolean())).thenReturn(null);

		assertNull(repository.findByMessageId("msg-missing"));
	}

	// ==================== 定向更新 ====================

	/** 场景：update 必须允许把 error_message / next_retry_time 显式写 null（updateById 做不到） */
	@Test
	void update_shouldSetNullableColumnsExplicitly() {
		repository.update(new MessageCompensationRecord());

		@SuppressWarnings({"unchecked", "rawtypes"})
		final ArgumentCaptor<UpdateWrapper<MessageCompensationDO>> wrapperCaptor =
				ArgumentCaptor.forClass(UpdateWrapper.class);
		verify(mapper).update(isNull(), wrapperCaptor.capture());
		String sqlSet = wrapperCaptor.getValue().getSqlSet();
		assertTrue(sqlSet.contains("error_message=") && sqlSet.contains("next_retry_time="),
				"error_message / next_retry_time 必须显式出现在 SET 子句中，实际 SET: " + sqlSet);
	}

	private void stubSelectIds(List<Long> ids) {
		List<MessageCompensationDO> rows = ids.stream().map(id -> {
			MessageCompensationDO recordDO = new MessageCompensationDO();
			recordDO.setId(id);
			return recordDO;
		}).toList();
		when(mapper.selectList(any(Wrapper.class))).thenReturn(rows);
	}
}

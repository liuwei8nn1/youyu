package com.youyu.ai.support;

import com.youyu.ai.domain.model.AiCallRecord;
import com.youyu.ai.domain.model.CallSettlement;
import com.youyu.ai.domain.repository.AiCallRecordRepository;

import java.util.ArrayList;
import java.util.List;

/**
 * 测试用账本：只收集记录，不落库。
 */
public class RecordingCallRecordRepository implements AiCallRecordRepository {

    private final List<AiCallRecord> records = new ArrayList<>();
    private final List<CallSettlement> settlements = new ArrayList<>();
    private long runningId;

    @Override
    public void save(AiCallRecord record) {
        records.add(record);
    }

    @Override
    public long saveRunning(AiCallRecord record) {
        records.add(record);
        return ++runningId;
    }

    @Override
    public void settle(Long id, CallSettlement settlement) {
        settlements.add(settlement);
    }

    @Override
    public int failStaleRunning(long olderThanMs) {
        return 0;
    }

    @Override
    public int clearContentByConversation(Long conversationId) {
        return 1;
    }

    public List<AiCallRecord> getRecords() {
        return records;
    }

    public List<CallSettlement> getSettlements() {
        return settlements;
    }

    public AiCallRecord single() {
        if (records.size() != 1) {
            throw new AssertionError("期望 1 条调用记录，实际 " + records.size());
        }
        return records.get(0);
    }
}

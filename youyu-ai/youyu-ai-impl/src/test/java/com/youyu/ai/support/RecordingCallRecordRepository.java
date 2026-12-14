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

    @Override
    public void save(AiCallRecord record) {
        records.add(record);
    }

    @Override
    public void settle(String requestId, CallSettlement settlement) {
        settlements.add(settlement);
    }

    @Override
    public int failStaleRunning(long olderThanMs) {
        return 0;
    }

    @Override
    public List<String> listStaleRunningRequestIds(long olderThanMs) {
        return List.of();
    }

    @Override
    public int clearContent(List<String> requestIds) {
        return requestIds == null ? 0 : requestIds.size();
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

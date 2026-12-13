package com.youyu.ai.support;

import com.youyu.ai.domain.model.AiCallRecord;
import com.youyu.ai.domain.repository.AiCallRecordRepository;

import java.util.ArrayList;
import java.util.List;

/**
 * 测试用账本：只收集记录，不落库。
 */
public class RecordingCallRecordRepository implements AiCallRecordRepository {

    private final List<AiCallRecord> records = new ArrayList<>();

    @Override
    public void save(AiCallRecord record) {
        records.add(record);
    }

    public List<AiCallRecord> getRecords() {
        return records;
    }

    public AiCallRecord single() {
        if (records.size() != 1) {
            throw new AssertionError("期望 1 条调用记录，实际 " + records.size());
        }
        return records.get(0);
    }
}
